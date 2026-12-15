package cz.osu.sportmeet.group.api.dto;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.group.domain.GroupVisibility;
import cz.osu.sportmeet.group.domain.MembershipRole;
import org.jspecify.annotations.NullMarked;

/**
 * REST representation of one group in the signed-in user's list of groups.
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
public record MyGroupResponse(Long id, String name, GroupVisibility visibility, MembershipRole myRole)
{
    /**
     * Validates required response attributes.
     *
     * @param id         group identifier
     * @param name       group name
     * @param visibility group visibility
     * @param myRole     role of the signed-in user in the group
     */
    public MyGroupResponse
    {
        Preconditions.checkNotNull(id, "id must not be null");
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(visibility, "visibility must not be null");
        Preconditions.checkNotNull(myRole, "myRole must not be null");
    }
}
