package cz.osu.sportmeet.group.api.access;

import org.jspecify.annotations.NullMarked;

/**
 * Public group authorization failure for event creation.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public final class EventActorInactiveException extends RuntimeException
{
    /**
     * Creates a client-safe authorization failure.
     */
    public EventActorInactiveException()
    {
        super("User account is inactive.");
    }
}
