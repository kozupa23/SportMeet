package cz.osu.sportmeet.group.api.access;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Public group-module contract for authorization of event operations.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public interface GroupEventAccessFacade
{
    /**
     * Resolves the active user and accessible valid groups, optionally restricted to one group.
     *
     * @param login   authenticated login
     * @param groupId optional group restriction
     * @return authorized scope
     */
    EventReadScope resolveEventReadScope(String login, @Nullable Long groupId);

    /**
     * Checks that an active user may create an event in an active group.
     * The group participates in optimistic conflict detection with concurrent membership or group changes.
     *
     * @param login   authenticated user login
     * @param groupId group identifier
     * @return identifier of the authorized event author
     * @throws EventGroupNotFoundException     if the group is unavailable or hidden
     * @throws EventGroupAccessDeniedException if the actor lacks the required role
     * @throws EventActorInactiveException     if the account is inactive
     */
    Long requireEventCreationPermission(String login, Long groupId);

    /**
     * Requires an active membership in a valid group, regardless of visibility.
     *
     * @param login   authenticated user login
     * @param groupId group identifier
     * @throws EventGroupNotFoundException     if the group is unavailable or hidden
     * @throws EventGroupAccessDeniedException if the actor is not a member
     * @throws EventActorInactiveException     if the account is inactive
     */
    void requireEventReadPermission(String login, Long groupId);

    /**
     * Resolves the active member authorized to read attendance.
     *
     * @param login   authenticated login
     * @param groupId group identifier
     * @return authorized user identifier
     */
    Long requireAttendanceReadPermission(String login, Long groupId);

    /**
     * Authorizes attendance writes with account and group concurrency protection.
     *
     * @param login   authenticated login
     * @param groupId group identifier
     * @return authorized user identifier
     */
    Long requireAttendanceWritePermission(String login, Long groupId);
}
