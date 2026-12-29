package cz.osu.sportmeet.discussion.api.dto;

import cz.osu.sportmeet.common.api.PageResponse;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * REST representation of the discussion of an event.
 *
 * @param eventId      event identifier
 * @param eventTitle   event title
 * @param discussionId discussion identifier, or null if the event has no valid discussion
 *                     (it was created before discussions were created with events)
 * @param threads      requested page of threads, newest first
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record EventDiscussionResponse(Long eventId, String eventTitle, @Nullable Long discussionId,
                                      PageResponse<ThreadResponse> threads)
{
}
