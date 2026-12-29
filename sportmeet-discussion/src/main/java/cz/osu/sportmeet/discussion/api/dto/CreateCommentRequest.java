package cz.osu.sportmeet.discussion.api.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Defines the request payload for adding a top-level comment or a reply; the URL decides which of them is added.
 * The text is validated by the application only after the access check, so that a non-member learns nothing
 * from a missing text. Unknown properties are rejected; that includes a {@code parentId}, so that an intended
 * reply is never stored as a top-level comment or under a different comment than the URL says.
 *
 * @param content comment text, or null when it was not sent
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record CreateCommentRequest(@Nullable String content)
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
        throw new IllegalArgumentException("Unknown comment property.");
    }
}
