package cz.osu.sportmeet.discussion.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.discussion.application.dto.EventWriteAccess;
import cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionEventNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException;
import cz.osu.sportmeet.event.api.access.EventLookupFacade;
import cz.osu.sportmeet.event.api.access.EventSummary;
import cz.osu.sportmeet.group.api.access.GroupAccessLevel;
import cz.osu.sportmeet.group.api.access.GroupMembershipLookupFacade;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Component;

/**
 * The only place of the rules who may read the discussion of an event and who may contribute to it. Today both
 * require an active user who is currently a member of the organizing group. Access for participants with the
 * {@code GOING} attendance will be added with UC-06 (KAN-481, OD-07-02/03).
 * <p>
 * Contributing to the discussion of a cancelled or finished event is allowed for now (OD-07-04). The group is not
 * locked, so a member removed exactly while their contribution is being saved may still succeed.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Component
public class EventDiscussionAccess
{
    private final UserLookupFacade userLookupFacade;
    private final GroupMembershipLookupFacade groupMembershipLookupFacade;
    private final EventLookupFacade eventLookupFacade;

    /**
     * Creates the access policy.
     *
     * @param userLookupFacade            identification of users
     * @param groupMembershipLookupFacade relation of a user to a group
     * @param eventLookupFacade           events of groups
     */
    public EventDiscussionAccess(UserLookupFacade userLookupFacade,
                                 GroupMembershipLookupFacade groupMembershipLookupFacade,
                                 EventLookupFacade eventLookupFacade)
    {
        this.userLookupFacade = Preconditions.checkNotNull(userLookupFacade, "userLookupFacade must not be null");
        this.groupMembershipLookupFacade = Preconditions.checkNotNull(groupMembershipLookupFacade,
                "groupMembershipLookupFacade must not be null");
        this.eventLookupFacade = Preconditions.checkNotNull(eventLookupFacade, "eventLookupFacade must not be null");
    }

    /**
     * Checks the account, then the group and membership, and only then looks the event up, so that a non-member
     * gets the same answer for an existing and a missing event.
     *
     * @param login   login of the signed-in user
     * @param groupId group identifier
     * @param eventId event identifier
     * @return the event whose discussion the user may read
     * @throws DiscussionUserInactiveException  if the account is not active
     * @throws DiscussionGroupNotFoundException if the group is unavailable, or private and the user is not a member
     * @throws DiscussionAccessDeniedException  if the group is public and the user is not a member
     * @throws DiscussionEventNotFoundException if the group has no such valid event
     */
    public EventSummary requireReadAccess(String login, Long groupId, Long eventId)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");

        Long userId = requireActiveUser(login);
        GroupAccessLevel level = groupMembershipLookupFacade.findAccessLevel(groupId, userId);
        // A switch expression must cover every level, so a level added later does not compile until it is decided here.
        return switch (level)
        {
            case MEMBER -> requireEvent(groupId, eventId);
            case PUBLIC_NON_MEMBER -> throw DiscussionAccessDeniedException.forReading();
            case PRIVATE_NON_MEMBER, UNAVAILABLE -> throw new DiscussionGroupNotFoundException();
        };
    }

    /**
     * Checks the right to contribute in the same order as {@link #requireReadAccess}: the account, then the group
     * and membership, and only then the event.
     *
     * @param login   login of the signed-in user
     * @param groupId group identifier
     * @param eventId event identifier
     * @return the event whose discussion the user may contribute to, with the identifier of the user
     * @throws DiscussionUserInactiveException  if the account is not active
     * @throws DiscussionGroupNotFoundException if the group is unavailable, or private and the user is not a member
     * @throws DiscussionAccessDeniedException  if the group is public and the user is not a member
     * @throws DiscussionEventNotFoundException if the group has no such valid event
     * @author Radek Smiga
     * @since 0.1.0
     */
    public EventWriteAccess requireWriteAccess(String login, Long groupId, Long eventId)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");

        Long userId = requireActiveUser(login);
        GroupAccessLevel level = groupMembershipLookupFacade.findAccessLevel(groupId, userId);
        // Deliberately separate from the read switch, so that the rule of writing can change on its own.
        return switch (level)
        {
            case MEMBER -> new EventWriteAccess(requireEvent(groupId, eventId), userId);
            case PUBLIC_NON_MEMBER -> throw DiscussionAccessDeniedException.forContributing();
            case PRIVATE_NON_MEMBER, UNAVAILABLE -> throw new DiscussionGroupNotFoundException();
        };
    }

    private Long requireActiveUser(String login)
    {
        return userLookupFacade.findActiveUserId(login).orElseThrow(DiscussionUserInactiveException::new);
    }

    private EventSummary requireEvent(Long groupId, Long eventId)
    {
        return eventLookupFacade.findValidEvent(groupId, eventId).orElseThrow(DiscussionEventNotFoundException::new);
    }
}
