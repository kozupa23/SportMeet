package cz.osu.sportmeet.discussion.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The thread is missing, invalidated or not part of the discussion of the event or group in the address.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class DiscussionThreadNotFoundException extends RuntimeException
{
    /**
     * Creates the exception.
     */
    public DiscussionThreadNotFoundException()
    {
        super("Thread not found.");
    }
}
