package cz.osu.sportmeet.group.api.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotBlank;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Request to add a registered user to a group as a regular member.
 * Unknown properties are rejected so that clients cannot assume, for example, that a role was applied.
 *
 * @param login login of the user to add
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record AddMemberRequest(@NotBlank String login)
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
        throw new IllegalArgumentException("Unknown member property.");
    }
}
