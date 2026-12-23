package cz.osu.sportmeet.event.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * Indicates that the requested event is unavailable in the specified group.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public final class EventNotFoundException extends RuntimeException
{
    /**
     * Creates a client-safe failure.
     */
    public EventNotFoundException()
    {
        super("Event not found.");
    }
}
