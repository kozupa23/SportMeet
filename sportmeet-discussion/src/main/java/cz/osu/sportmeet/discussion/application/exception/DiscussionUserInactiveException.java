package cz.osu.sportmeet.discussion.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The signed-in user's account is no longer active.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class DiscussionUserInactiveException extends RuntimeException
{
    /**
     * Creates an error indicating an inactive account.
     */
    public DiscussionUserInactiveException()
    {
        super("The user account is not active.");
    }
}
