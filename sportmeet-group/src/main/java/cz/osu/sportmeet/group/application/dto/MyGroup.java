package cz.osu.sportmeet.group.application.dto;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.group.domain.GroupVisibility;
import cz.osu.sportmeet.group.domain.MembershipRole;
import org.jspecify.annotations.NullMarked;

/**
 * Provides an item of the list of groups the signed-in user is a member of.
 *
 * @param id         group identifier
 * @param name       group name
 * @param visibility group visibility
 * @param myRole     role of the signed-in user in the group
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record MyGroup(Long id, String name, GroupVisibility visibility, MembershipRole myRole)
{
    /**
     * Validates the required values of a list item.
     *
     * @param id         group identifier
     * @param name       group name
     * @param visibility group visibility
     * @param myRole     role of the signed-in user in the group
     */
    public MyGroup
    {
        Preconditions.checkNotNull(id, "id must not be null");
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(visibility, "visibility must not be null");
        Preconditions.checkNotNull(myRole, "myRole must not be null");
    }
}
