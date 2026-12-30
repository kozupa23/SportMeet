package cz.osu.sportmeet.discussion.api.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Defines the request payload for founding a thread.
 * The title is validated by the application only after the access check, so that a non-member learns nothing
 * from a missing title. Unknown properties (for example an {@code authorId} or a {@code createdAt}) are rejected,
 * so that clients cannot assume they were applied.
 *
 * @param title thread title, or null when it was not sent
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record CreateThreadRequest(@Nullable String title)
{
    /**
     * Fails deserialization for any property not declared by this request.
     *
     * @param name  unknown property name
     * @param value ignored value
     * @throws IllegalArgumentException always; reported to the client as HTTP 400
     * @author Radek Smiga
     * @since 0.1.0
     */
    @JsonAnySetter
    void rejectUnknownProperty(String name, @Nullable Object value)
    {
        throw new IllegalArgumentException("Unknown thread property.");
    }
}
