package cz.osu.sportmeet.group.application;

import cz.osu.sportmeet.common.application.PageResult;
import cz.osu.sportmeet.group.application.dto.AddMemberInput;
import cz.osu.sportmeet.group.application.dto.CreateGroupInput;
import cz.osu.sportmeet.group.application.dto.CreatedGroup;
import cz.osu.sportmeet.group.application.dto.GroupDetail;
import cz.osu.sportmeet.group.application.dto.MyGroup;
import cz.osu.sportmeet.group.application.dto.UpdateGroupInput;
import cz.osu.sportmeet.group.application.exception.GroupAccessDeniedException;
import cz.osu.sportmeet.group.application.exception.GroupNotFoundException;
import cz.osu.sportmeet.group.application.exception.InactiveUserException;
import cz.osu.sportmeet.group.application.exception.MemberNotFoundException;
import cz.osu.sportmeet.group.application.exception.MemberNotRemovableException;
import cz.osu.sportmeet.group.application.exception.MembershipAlreadyEndedException;
import org.jspecify.annotations.NullMarked;

/**
 * Use cases for managing sports groups.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public interface GroupFacade
{
    /**
     * Founds a group with the signed-in user as its only active {@code OWNER}.
     * The group and the owner membership are stored atomically. {@code GroupCreated} is published in the same
     * transaction, so an exception thrown by its listener cancels the founding.
     *
     * @param login login of the signed-in user, taken from the session
     * @param input group attributes
     * @return information about the founded group
     * @throws cz.osu.sportmeet.group.application.exception.InactiveUserException if the user is not active
     * @throws cz.osu.sportmeet.common.application.InvalidInputException          if the group data is invalid
     */
    CreatedGroup createGroup(String login, CreateGroupInput input);

    /**
     * Returns a valid group in the scope the signed-in user may see: current members see the group
     * with its current members, non-members see only basic information of a public group.
     *
     * @param login   login of the signed-in user, taken from the session
     * @param groupId group identifier
     * @return group information
     * @throws cz.osu.sportmeet.group.application.exception.InactiveUserException  if the user is not active
     * @throws cz.osu.sportmeet.group.application.exception.GroupNotFoundException if the group does not exist,
     *                                                                             is invalidated or is private
     *                                                                             and the user is not a member
     */
    GroupDetail getGroup(String login, Long groupId);

    /**
     * Changes the name, description and/or visibility of a valid group; only its {@code OWNER} may do so.
     * Every actual change is recorded in the group history in the same transaction.
     *
     * @param login   login of the signed-in user, taken from the session
     * @param groupId group identifier
     * @param input   requested changes and the version they are based on
     * @return group information after the change
     * @throws cz.osu.sportmeet.group.application.exception.InactiveUserException                if the user is
     *                                                                                           not active
     * @throws cz.osu.sportmeet.group.application.exception.GroupNotFoundException               if the group
     *                                                                                           does not exist,
     *                                                                                           is invalidated
     *                                                                                           or is private
     *                                                                                           and the user is
     *                                                                                           not a member
     * @throws cz.osu.sportmeet.group.application.exception.GroupAccessDeniedException           if the user is
     *                                                                                           not the owner
     * @throws cz.osu.sportmeet.common.application.InvalidInputException                         if nothing is
     *                                                                                           requested or a
     *                                                                                           value is invalid
     * @throws cz.osu.sportmeet.group.application.exception.ConcurrentGroupModificationException if the group
     *                                                                                           changed after
     *                                                                                           the client read it
     */
    GroupDetail updateGroup(String login, Long groupId, UpdateGroupInput input);

    /**
     * Adds an existing active user to a valid group as an active {@code MEMBER}; only the {@code OWNER}
     * or {@code SECONDARY_OWNER} of the group may do so. The change is recorded in the group history.
     * A successful call increases the group version by one. A conflict detected only when the transaction
     * commits leaves the transactional proxy as Spring {@code ConcurrencyFailureException}, which is mapped
     * to HTTP 409 like {@code ConcurrentGroupModificationException}.
     *
     * @param login   login of the signed-in user, taken from the session
     * @param groupId group identifier
     * @param input   login of the user to add
     * @return group information with the current members after the change
     * @throws cz.osu.sportmeet.group.application.exception.InactiveUserException      if the signed-in user is
     *                                                                                 not active
     * @throws cz.osu.sportmeet.group.application.exception.GroupNotFoundException     if the group does not
     *                                                                                 exist, is invalidated or
     *                                                                                 is private and the user
     *                                                                                 is not a member
     * @throws cz.osu.sportmeet.group.application.exception.GroupAccessDeniedException if the user may not add
     *                                                                                 members
     * @throws cz.osu.sportmeet.group.application.exception.UnknownUserException       if no active user with
     *                                                                                 the login exists
     * @throws cz.osu.sportmeet.group.application.exception.AlreadyMemberException     if the user already is
     *                                                                                 an active member
     * @throws cz.osu.sportmeet.group.application.exception.ConcurrentGroupModificationException if a concurrent
     *                                                                                 change was detected
     *                                                                                 while inserting the
     *                                                                                 membership
     */
    GroupDetail addMember(String login, Long groupId, AddMemberInput input);

    /**
     * Removes an active member from a valid group by ending their membership. Only the {@code OWNER} may remove
     * members, and only those with the {@code MEMBER} role; the group owner is never removable. The change is
     * recorded in the group history. A successful call increases the group version by one. A conflict detected
     * only when the transaction commits leaves the transactional proxy as Spring {@code ConcurrencyFailureException},
     * which is mapped to HTTP 409 like {@code ConcurrentGroupModificationException}.
     *
     * @param login        login of the signed-in user, taken from the session
     * @param groupId      group identifier
     * @param memberUserId identifier of the user whose membership is to end
     * @return group information with the current members after the change
     * @throws InactiveUserException           if the signed-in user is not active
     * @throws GroupNotFoundException          if the group does not exist, is invalidated or is private and the
     *                                         user is not a member
     * @throws GroupAccessDeniedException      if the user may not remove members
     * @throws MembershipAlreadyEndedException if the user has no active membership but an ended one
     * @throws MemberNotFoundException         if the user has no valid membership in the group
     * @throws MemberNotRemovableException     if the member is the group owner or has a role that may not be removed
     */
    GroupDetail removeMember(String login, Long groupId, Long memberUserId);

    /**
     * Lists the valid groups the signed-in user is a current member of, sorted by name and then by identifier.
     *
     * @param login login of the signed-in user, taken from the session
     * @param page  zero-based page number
     * @param size  page size, from 1 to 100
     * @return requested page of groups with the user's role in each
     * @throws cz.osu.sportmeet.common.application.InvalidInputException          if the paging is invalid
     * @throws cz.osu.sportmeet.group.application.exception.InactiveUserException if the user is not active
     * @since 0.1.0
     */
    PageResult<MyGroup> listMyGroups(String login, int page, int size);
}
