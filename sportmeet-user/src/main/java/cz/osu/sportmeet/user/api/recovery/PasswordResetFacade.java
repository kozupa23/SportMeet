package cz.osu.sportmeet.user.api.recovery;

import org.jspecify.annotations.NullMarked;

/**
 * Account recovery use case independent of HTTP and SMTP transports.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public interface PasswordResetFacade
{
    /**
     * Requests delivery of a reset link to the current address of an eligible account.
     * Unknown and ineligible accounts are silently ignored.
     *
     * @param email submitted account email
     */
    void requestReset(String email);

    /**
     * Consumes a one-time credential and replaces the account password atomically.
     *
     * @param token        recovery credential from the email
     * @param newPassword  requested new password
     * @param confirmation repeated new password
     * @throws InvalidResetTokenException if the credential cannot be consumed
     */
    void reset(String token, String newPassword, String confirmation);
}
