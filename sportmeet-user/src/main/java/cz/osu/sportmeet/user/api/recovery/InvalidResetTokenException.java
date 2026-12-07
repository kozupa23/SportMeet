package cz.osu.sportmeet.user.api.recovery;

import org.jspecify.annotations.NullMarked;

/**
 * Generic public error for invalid, expired or consumed recovery credentials.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public final class InvalidResetTokenException extends RuntimeException
{
    /**
     * Creates a message that cannot disclose any token or account information.
     */
    public InvalidResetTokenException()
    {
        super("The recovery link is invalid or expired.");
    }
}
