package cz.osu.sportmeet.api.password;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.NullMarked;

/**
 * Unauthenticated request for delivery to an account's current email address.
 *
 * @param email email address entered by the requester
 * @since 0.1.0
 */
@NullMarked
public record PasswordResetRequest(@NotBlank @Size(max = 254) String email)
{
}
