package cz.osu.sportmeet.group.api.access;

import org.jspecify.annotations.NullMarked;

/**
 * Public group-module contract for authorization of event creation.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public interface GroupEventAccessFacade
{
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
}
