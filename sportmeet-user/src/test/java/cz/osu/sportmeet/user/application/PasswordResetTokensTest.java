package cz.osu.sportmeet.user.application;

import cz.osu.sportmeet.user.api.recovery.InvalidResetTokenException;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests entropy representation, digest determinism and malformed-token rejection.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class PasswordResetTokensTest
{
    @Test
    void generatedCredentialsAreUrlSafeAndNotRepeated()
    {
        String first = PasswordResetTokens.generate();
        String second = PasswordResetTokens.generate();

        assertThat(first).matches("[A-Za-z0-9_-]{43}");
        assertThat(second).matches("[A-Za-z0-9_-]{43}").isNotEqualTo(first);
        assertThat(PasswordResetTokens.digest(first)).matches("[0-9a-f]{64}");
        assertThat(PasswordResetTokens.digest(first)).isEqualTo(PasswordResetTokens.digest(first));
        assertThat(PasswordResetTokens.digest(second)).isNotEqualTo(PasswordResetTokens.digest(first));
    }

    @Test
    void rejectsMalformedCredentialsWithoutEchoingTheInput()
    {
        assertThatThrownBy(() -> PasswordResetTokens.digest("/unsafe?secret"))
                .isInstanceOf(InvalidResetTokenException.class)
                .hasMessageNotContaining("unsafe");
    }
}
