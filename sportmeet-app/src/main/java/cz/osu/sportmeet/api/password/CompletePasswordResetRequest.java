package cz.osu.sportmeet.api.password;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.NullMarked;

/**
 * Completes the recovery flow using a single-use token and a confirmed password.
 *
 * @param token        secret received by email
 * @param newPassword  replacement password
 * @param confirmation repeated password
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record CompletePasswordResetRequest(
        @NotBlank @Size(max = 128) String token,
        @NotBlank String newPassword,
        @NotBlank String confirmation)
{
}
