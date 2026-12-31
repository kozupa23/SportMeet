package cz.osu.sportmeet.discussion.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The event or the group has no valid discussion, so nothing can be written into it.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class DiscussionNotFoundException extends RuntimeException
{
    /**
     * Creates the exception.
     *
     * @author Radek Smiga
     * @since 0.1.0
     */
    public DiscussionNotFoundException()
    {
        super("Discussion not found.");
    }
}
