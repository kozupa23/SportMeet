package cz.osu.sportmeet.group.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * No active user with the requested login exists, so they cannot be added to a group.
 * The message deliberately does not contain the submitted login.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class UnknownUserException extends RuntimeException
{
    /**
     * Creates an error indicating an unknown or inactive user.
     */
    public UnknownUserException()
    {
        super("No active user with this login exists.");
    }
}
