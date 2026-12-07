package cz.osu.sportmeet.user.api.recovery;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.NullMarked;

/**
 * Transient event containing the recovery secret for delivery AFTER database commit.
 * Never log or persist the event itself.
 *
 * @param email current account address
 * @param token raw one-time credential
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record PasswordResetIssued(String email, String token)
{
    /**
     * Validates event values without including secrets in errors.
     */
    public PasswordResetIssued
    {
        Preconditions.checkNotNull(email, "email must not be null");
        Preconditions.checkNotNull(token, "token must not be null");
    }

    /**
     * Returns a redacted description.
     *
     * @return safe description
     */
    @Override
    public String toString()
    {
        return "PasswordResetIssued[redacted]";
    }
}
