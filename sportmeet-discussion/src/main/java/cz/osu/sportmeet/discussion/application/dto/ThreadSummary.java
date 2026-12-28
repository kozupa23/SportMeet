package cz.osu.sportmeet.discussion.application.dto;

import cz.osu.sportmeet.user.api.lookup.UserSummary;
import org.jspecify.annotations.NullMarked;

import java.time.OffsetDateTime;

/**
 * One thread in the list of threads of a discussion.
 *
 * @param id        thread identifier
 * @param title     thread title
 * @param author    thread author
 * @param createdAt creation time
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record ThreadSummary(Long id, String title, UserSummary author, OffsetDateTime createdAt)
{
}
