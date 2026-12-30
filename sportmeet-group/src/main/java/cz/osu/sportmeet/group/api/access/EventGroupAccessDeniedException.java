package cz.osu.sportmeet.group.api.access;

import org.jspecify.annotations.NullMarked;

/**
 * Public group authorization failure for event operations.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public final class EventGroupAccessDeniedException extends RuntimeException
{
    /**
     * Creates a client-safe authorization failure.
     */
    public EventGroupAccessDeniedException()
    {
        super("Event creation is not permitted.");
    }

    /**
     * Creates an authorization failure with a client-safe message.
     *
     * @param message safe failure description
     */
    public EventGroupAccessDeniedException(String message)
    {
        super(com.google.common.base.Preconditions.checkNotNull(message, "message must not be null"));
    }
}
