package cz.osu.sportmeet.api.password;

import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies request limits and independent IP/email buckets.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class PasswordResetRateLimiterTest
{
    @Test
    void limitsInitiationPerIpAddress()
    {
        PasswordResetRateLimiter limiter = new PasswordResetRateLimiter();
        for (int attempt = 0; attempt < 10; attempt++)
        {
            assertThat(limiter.allowRequestIp("192.0.2.1")).isTrue();
        }
        assertThat(limiter.allowRequestIp("192.0.2.1")).isFalse();
        assertThat(limiter.allowRequestIp("192.0.2.2")).isTrue();
    }

    @Test
    void emailLimitCannotBeBypassedUsingDifferentCase()
    {
        PasswordResetRateLimiter limiter = new PasswordResetRateLimiter();
        assertThat(limiter.allowRequestEmail("TEST@example.com")).isTrue();
        assertThat(limiter.allowRequestEmail("test@example.com")).isTrue();
        assertThat(limiter.allowRequestEmail(" Test@Example.Com ")).isTrue();
        assertThat(limiter.allowRequestEmail("test@example.com")).isFalse();
    }

    @Test
    void limitsAttemptsToCompleteRecovery()
    {
        PasswordResetRateLimiter limiter = new PasswordResetRateLimiter();
        for (int attempt = 0; attempt < 10; attempt++)
        {
            assertThat(limiter.allowCompletionIp("192.0.2.1")).isTrue();
        }
        assertThat(limiter.allowCompletionIp("192.0.2.1")).isFalse();
    }
}
