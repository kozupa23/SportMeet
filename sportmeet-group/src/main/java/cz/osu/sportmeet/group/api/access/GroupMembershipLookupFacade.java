package cz.osu.sportmeet.group.api.access;

import org.jspecify.annotations.NullMarked;

/**
 * Public group-module contract telling other modules how a user relates to a group.
 * It only reads: unlike {@link GroupEventAccessFacade} it does not increase the group version,
 * so it is safe to use while serving read requests.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public interface GroupMembershipLookupFacade
{
    /**
     * Determines the access level of a user to a group. Every state, including a missing group, is a regular
     * result and no exception is thrown for it. Nothing is modified; in particular the group version stays
     * unchanged, unlike with {@link GroupEventAccessFacade}. The user account itself is not checked.
     *
     * @param groupId group identifier
     * @param userId  user identifier
     * @return access level of the user
     */
    GroupAccessLevel findAccessLevel(Long groupId, Long userId);
}
