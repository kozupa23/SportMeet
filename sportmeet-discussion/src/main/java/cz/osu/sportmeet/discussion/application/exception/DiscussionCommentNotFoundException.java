package cz.osu.sportmeet.discussion.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The comment is missing, invalidated or not part of the thread.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class DiscussionCommentNotFoundException extends RuntimeException
{
    /**
     * Creates the exception.
     */
    public DiscussionCommentNotFoundException()
    {
        super("Comment not found.");
    }
}
