package cz.osu.sportmeet.config;

import cz.osu.sportmeet.discussion.api.access.DiscussionStreamAccess;
import cz.osu.sportmeet.user.api.recovery.PasswordResetCompleted;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authentication.event.LogoutSuccessEvent;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests that the end of a session ends the streams of its user and that a failure of it stays without consequences.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@ExtendWith(OutputCaptureExtension.class)
class DiscussionStreamCleanupTest
{
    private static final LogoutSuccessEvent LOGOUT =
            new LogoutSuccessEvent(new TestingAuthenticationToken("secret-login", null));
    private static final PasswordResetCompleted PASSWORD_RESET =
            new PasswordResetCompleted("secret-login", OffsetDateTime.parse("2026-12-30T17:05:00Z"));

    private final DiscussionStreamAccess streams = mock(DiscussionStreamAccess.class);
    private final DiscussionStreamCleanup cleanup = new DiscussionStreamCleanup(streams);

    @Test
    void logoutClosesStreamsOfTheUser()
    {
        cleanup.onLogout(LOGOUT);

        verify(streams).closeStreams("secret-login");
    }

    @Test
    void passwordResetClosesStreamsOfTheUser()
    {
        cleanup.onPasswordResetCompleted(PASSWORD_RESET);

        verify(streams).closeStreams("secret-login");
    }

    /**
     * The session no longer exists and the password is already changed, so neither may end with an error.
     */
    @Test
    void failureIsOnlyLoggedWithoutTheLogin(CapturedOutput output)
    {
        doThrow(new IllegalStateException("Failure of secret-login")).when(streams).closeStreams("secret-login");

        assertThatCode(() -> cleanup.onLogout(LOGOUT)).doesNotThrowAnyException();
        assertThatCode(() -> cleanup.onPasswordResetCompleted(PASSWORD_RESET)).doesNotThrowAnyException();

        assertThat(output).contains("java.lang.IllegalStateException").doesNotContain("secret-login");
    }
}
