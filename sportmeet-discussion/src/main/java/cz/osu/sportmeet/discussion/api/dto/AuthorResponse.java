package cz.osu.sportmeet.discussion.api.dto;

import org.jspecify.annotations.NullMarked;

/**
 * Public identification of an author.
 *
 * @param id          user identifier
 * @param displayName visible name
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record AuthorResponse(Long id, String displayName)
{
}
