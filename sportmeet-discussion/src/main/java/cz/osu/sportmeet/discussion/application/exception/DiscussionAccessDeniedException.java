package cz.osu.sportmeet.discussion.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The user knows about the group, because it is public, but may not read its discussions.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class DiscussionAccessDeniedException extends RuntimeException
{
    /**
     * Creates an error indicating a missing permission.
     */
    public DiscussionAccessDeniedException()
    {
        super("You are not allowed to read this discussion.");
    }
}
