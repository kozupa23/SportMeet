package cz.osu.sportmeet.discussion.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The user signed out, or changed the password, while the request was being processed.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class DiscussionSignedOutException extends RuntimeException
{
    /**
     * Creates an error indicating a sign-in that has just ended.
     */
    public DiscussionSignedOutException()
    {
        super("The user is no longer signed in.");
    }
}
