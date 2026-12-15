package cz.osu.sportmeet.group.application.dto;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.group.domain.GroupVisibility;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Requested changes of a group; {@code null} values are left unchanged.
 * A provided description replaces the current one; a blank description removes it.
 *
 * @param name        new name, or null to keep the current one
 * @param description new description, or null to keep the current one
 * @param visibility  new visibility, or null to keep the current one
 * @param version     version of the group the client based the change on
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record UpdateGroupInput(@Nullable String name, @Nullable String description,
                               @Nullable GroupVisibility visibility, Long version)
{
    /**
     * Validates that the version is present.
     *
     * @param name        new name, or null
     * @param description new description, or null
     * @param visibility  new visibility, or null
     * @param version     version the change is based on
     */
    public UpdateGroupInput
    {
        Preconditions.checkNotNull(version, "version must not be null");
    }
}
