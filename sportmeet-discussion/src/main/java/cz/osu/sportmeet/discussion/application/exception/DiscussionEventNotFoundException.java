package cz.osu.sportmeet.discussion.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The event does not exist, has been invalidated or belongs to another group.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class DiscussionEventNotFoundException extends RuntimeException
{
    /**
     * Creates an error indicating an unavailable event.
     */
    public DiscussionEventNotFoundException()
    {
        super("Event not found.");
    }
}
