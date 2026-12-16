package cz.osu.sportmeet.group.api.access;

import org.jspecify.annotations.NullMarked;

/**
 * Public group authorization failure for event creation.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public final class EventGroupNotFoundException extends RuntimeException
{
    /**
     * Creates a client-safe authorization failure.
     */
    public EventGroupNotFoundException()
    {
        super("Group is not available.");
    }
}
