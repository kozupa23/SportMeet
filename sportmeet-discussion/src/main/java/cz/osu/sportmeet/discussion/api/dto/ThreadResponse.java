package cz.osu.sportmeet.discussion.api.dto;

import org.jspecify.annotations.NullMarked;

import java.time.OffsetDateTime;

/**
 * REST representation of one thread in the list of threads.
 *
 * @param id        thread identifier
 * @param title     thread title
 * @param author    thread author
 * @param createdAt creation time in UTC
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record ThreadResponse(Long id, String title, AuthorResponse author, OffsetDateTime createdAt)
{
}
