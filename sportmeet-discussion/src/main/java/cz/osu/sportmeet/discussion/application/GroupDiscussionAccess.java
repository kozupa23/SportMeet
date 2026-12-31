package cz.osu.sportmeet.discussion.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException;
import cz.osu.sportmeet.group.api.access.GroupAccessLevel;
import cz.osu.sportmeet.group.api.access.GroupMembershipLookupFacade;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Component;

/**
 * The only place of the rules who may read the discussion of a group and who may contribute to it. Today both require
 * an active user who is currently a member of the valid group, in any role. A public group makes no exception, because
 * its visibility only concerns its basic data (KAN-481, OD-07-01; BR-07-06).
 * <p>
 * It is separate from {@link EventDiscussionAccess} on purpose: attending an event of the group will give a right to
 * the discussion of that event (UC-06), but never to the discussion of the group. The group is not locked, so
 * a member removed exactly while their contribution is being saved may still succeed.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Component
public class GroupDiscussionAccess
{
    private final UserLookupFacade userLookupFacade;
    private final GroupMembershipLookupFacade groupMembershipLookupFacade;

    /**
     * Creates the access policy.
     *
     * @param userLookupFacade            identification of users
     * @param groupMembershipLookupFacade relation of a user to a group
     * @author Radek Smiga
     * @since 0.1.0
     */
    public GroupDiscussionAccess(UserLookupFacade userLookupFacade,
                                 GroupMembershipLookupFacade groupMembershipLookupFacade)
    {
        this.userLookupFacade = Preconditions.checkNotNull(userLookupFacade, "userLookupFacade must not be null");
        this.groupMembershipLookupFacade = Preconditions.checkNotNull(groupMembershipLookupFacade,
                "groupMembershipLookupFacade must not be null");
    }

    /**
     * Checks the account and then the group and membership. It has to be called for every request, so that a member who
     * has left or a group invalidated in the meantime stops the reading.
     *
     * @param login   login of the signed-in user
     * @param groupId group identifier
     * @return identifier of the user, who may read the discussion of the group
     * @throws DiscussionUserInactiveException  if the account is not active
     * @throws DiscussionGroupNotFoundException if the group is unavailable, or private and the user is not a member
     * @throws DiscussionAccessDeniedException  if the group is public and the user is not a member
     * @author Radek Smiga
     * @since 0.1.0
     */
    public Long requireReadAccess(String login, Long groupId)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");

        Long userId = requireActiveUser(login);
        GroupAccessLevel level = groupMembershipLookupFacade.findAccessLevel(groupId, userId);
        // A switch expression must cover every level, so a level added later does not compile until it is decided here.
        return switch (level)
        {
            case MEMBER -> userId;
            case PUBLIC_NON_MEMBER -> throw DiscussionAccessDeniedException.forReading();
            case PRIVATE_NON_MEMBER, UNAVAILABLE -> throw new DiscussionGroupNotFoundException();
        };
    }

    /**
     * Checks the right to contribute in the same order as {@link #requireReadAccess}. The two rules are kept apart, so
     * that one of them can change without the other.
     *
     * @param login   login of the signed-in user
     * @param groupId group identifier
     * @return identifier of the user, who may contribute to the discussion of the group
     * @throws DiscussionUserInactiveException  if the account is not active
     * @throws DiscussionGroupNotFoundException if the group is unavailable, or private and the user is not a member
     * @throws DiscussionAccessDeniedException  if the group is public and the user is not a member
     * @author Radek Smiga
     * @since 0.1.0
     */
    public Long requireWriteAccess(String login, Long groupId)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");

        Long userId = requireActiveUser(login);
        GroupAccessLevel level = groupMembershipLookupFacade.findAccessLevel(groupId, userId);
        return switch (level)
        {
            case MEMBER -> userId;
            case PUBLIC_NON_MEMBER -> throw DiscussionAccessDeniedException.forContributing();
            case PRIVATE_NON_MEMBER, UNAVAILABLE -> throw new DiscussionGroupNotFoundException();
        };
    }

    private Long requireActiveUser(String login)
    {
        return userLookupFacade.findActiveUserId(login).orElseThrow(DiscussionUserInactiveException::new);
    }
}
