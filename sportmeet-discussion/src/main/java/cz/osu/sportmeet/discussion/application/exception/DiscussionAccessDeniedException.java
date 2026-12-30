package cz.osu.sportmeet.discussion.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The user knows about the group, because it is public, but may not read or contribute to its discussions.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class DiscussionAccessDeniedException extends RuntimeException
{
    private DiscussionAccessDeniedException(String message)
    {
        super(message);
    }

    /**
     * Creates an error indicating a missing permission to read a discussion.
     *
     * @return the error
     * @author Radek Smiga
     * @since 0.1.0
     */
    public static DiscussionAccessDeniedException forReading()
    {
        return new DiscussionAccessDeniedException("You are not allowed to read this discussion.");
    }

    /**
     * Creates an error indicating a missing permission to contribute to a discussion.
     *
     * @return the error
     * @author Radek Smiga
     * @since 0.1.0
     */
    public static DiscussionAccessDeniedException forContributing()
    {
        return new DiscussionAccessDeniedException("You are not allowed to contribute to this discussion.");
    }
}
