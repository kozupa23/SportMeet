package cz.osu.sportmeet.group.api.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import cz.osu.sportmeet.group.domain.GroupVisibility;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Optional group properties to change; omitted properties remain unchanged.
 * {@code "description": ""} removes the description.
 * The {@code version} from the group detail is required: if the group changed in the meantime,
 * the request is rejected with HTTP 409 instead of silently overwriting the newer data.
 * Unknown properties are rejected so that clients cannot assume they were applied.
 *
 * @param name        new name
 * @param description new description, or empty to remove it
 * @param visibility  new visibility
 * @param version     version of the group the change is based on
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record UpdateGroupRequest(
        @Nullable String name,
        @Nullable String description,
        @Nullable GroupVisibility visibility,
        @NotNull Long version)
{
    /**
     * Fails deserialization for any property not declared by this request.
     *
     * @param name  unknown property name
     * @param value ignored value
     * @throws IllegalArgumentException always; reported to the client as HTTP 400
     */
    @JsonAnySetter
    void rejectUnknownProperty(String name, @Nullable Object value)
    {
        throw new IllegalArgumentException("Unknown group property.");
    }
}
