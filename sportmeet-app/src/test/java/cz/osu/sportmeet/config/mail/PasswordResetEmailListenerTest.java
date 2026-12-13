package cz.osu.sportmeet.config.mail;

import cz.osu.sportmeet.common.mail.EmailMessage;
import cz.osu.sportmeet.common.mail.EmailSender;
import cz.osu.sportmeet.user.api.recovery.PasswordResetIssued;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests trusted URL enforcement and message delivery without an SMTP server.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class PasswordResetEmailListenerTest
{
    @Test
    void rejectsInsecurePublicRecoveryUrl()
    {
        assertThatThrownBy(() -> new PasswordResetEmailListener(mock(EmailSender.class),
                "http://public.example/reset", "Configured subject",
                "Configured body: {link}", new MockEnvironment()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sendsLinkToCurrentAddress()
    {
        EmailSender sender = mock(EmailSender.class);
        PasswordResetEmailListener listener = new PasswordResetEmailListener(sender,
                "https://sportmeet.example/reset-password", "Configured subject",
                "Configured body: {link}", new MockEnvironment());
        String raw = "A".repeat(43);

        listener.onPasswordResetIssued(new PasswordResetIssued("runner@example.com", raw));

        org.mockito.ArgumentCaptor<EmailMessage> captured =
                org.mockito.ArgumentCaptor.forClass(EmailMessage.class);
        verify(sender).send(captured.capture());
        assertThat(captured.getValue().recipient()).isEqualTo("runner@example.com");
        assertThat(captured.getValue().subject()).isEqualTo("Configured subject");
        assertThat(captured.getValue().body()).isEqualTo(
                "Configured body: https://sportmeet.example/reset-password?token=" + raw);
    }

    @Test
    void neverPropagatesSensitiveTransportFailures()
    {
        EmailSender sender = mock(EmailSender.class);
        doThrow(new IllegalStateException("token-secret"))
                .when(sender).send(any(EmailMessage.class));
        PasswordResetEmailListener listener = new PasswordResetEmailListener(sender,
                "https://sportmeet.example/reset-password", "Configured subject",
                "Configured body: {link}", new MockEnvironment());

        listener.onPasswordResetIssued(new PasswordResetIssued("runner@example.com", "A".repeat(43)));
    }
}
