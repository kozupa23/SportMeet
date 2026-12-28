package cz.osu.sportmeet.discussion.application.dto;

import cz.osu.sportmeet.common.application.PageResult;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Discussion of an event with one page of its threads.
 *
 * @param eventId      event identifier
 * @param eventTitle   event title
 * @param discussionId discussion identifier, or null if no discussion has been created for the event yet
 * @param threads      requested page of threads, newest first
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record EventDiscussion(Long eventId, String eventTitle, @Nullable Long discussionId,
                              PageResult<ThreadSummary> threads)
{
}
