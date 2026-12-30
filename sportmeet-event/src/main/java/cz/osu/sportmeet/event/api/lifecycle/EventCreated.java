package cz.osu.sportmeet.event.api.lifecycle;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.NullMarked;

import java.time.OffsetDateTime;

/**
 * A sports event has been created. It is published synchronously inside the transaction that creates
 * the event, so the event is not committed yet. Every path creating a sports event, including future
 * recurring events (KAN-401), must publish it. An exception thrown by a listener cancels the creation.
 *
 * @param eventId   identifier of the created event
 * @param authorId  identifier of the user who created the event
 * @param createdAt creation time of the event
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record EventCreated(Long eventId, Long authorId, OffsetDateTime createdAt)
{
    /**
     * Checks that all values were provided.
     *
     * @author Radek Smiga
     * @since 0.1.0
     */
    public EventCreated
    {
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(authorId, "authorId must not be null");
        Preconditions.checkNotNull(createdAt, "createdAt must not be null");
    }
}
