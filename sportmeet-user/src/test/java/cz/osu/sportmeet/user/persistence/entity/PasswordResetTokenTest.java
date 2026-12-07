package cz.osu.sportmeet.user.persistence.entity;

import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of expiry and single-use recovery credential semantics.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class PasswordResetTokenTest
{
    @Test
    void expiresExactlyAtDeadline()
    {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        PasswordResetToken token = PasswordResetToken.issue(1L, "a".repeat(64), 0,
                now, now.plusMinutes(30));

        assertThat(token.isUsableAt(now.plusMinutes(29))).isTrue();
        assertThat(token.isUsableAt(now.plusMinutes(30))).isFalse();
        assertThat(token.isUsableAt(now.plusMinutes(31))).isFalse();
    }

    @Test
    void consumedCredentialCanNeverBeUsedAgain()
    {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        PasswordResetToken token = PasswordResetToken.issue(1L, "b".repeat(64), 0,
                now, now.plusMinutes(30));

        token.consume(now.plusSeconds(5));

        assertThat(token.isUsableAt(now.plusSeconds(10))).isFalse();
        assertThatThrownBy(() -> token.consume(now.plusSeconds(10)))
                .isInstanceOf(IllegalStateException.class);
    }
}
