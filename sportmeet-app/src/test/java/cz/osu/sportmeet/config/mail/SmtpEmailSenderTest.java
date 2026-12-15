package cz.osu.sportmeet.config.mail;

import cz.osu.sportmeet.common.mail.EmailMessage;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for mapping safe messages to Spring's SMTP sender and propagating failures.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class SmtpEmailSenderTest
{
    @Test
    void shouldSendMessageUsingConfiguredSender()
    {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        SmtpEmailSender sender = new SmtpEmailSender(mailSender, "no-reply@sportmeet.local");
        EmailMessage message = new EmailMessage("guest@example.com", "SportMeet invitation", "Join our group.");

        sender.send(message);

        ArgumentCaptor<SimpleMailMessage> captured = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captured.capture());
        SimpleMailMessage smtpMessage = captured.getValue();
        assertThat(smtpMessage.getFrom()).isEqualTo("no-reply@sportmeet.local");
        assertThat(smtpMessage.getTo()).containsExactly("guest@example.com");
        assertThat(smtpMessage.getSubject()).isEqualTo("SportMeet invitation");
        assertThat(smtpMessage.getText()).isEqualTo("Join our group.");
    }

    @Test
    void shouldRejectInvalidConfiguredSender()
    {
        JavaMailSender mailSender = mock(JavaMailSender.class);

        assertThatThrownBy(() -> new SmtpEmailSender(mailSender, "sender@example.com\r\nBcc: test@example.com"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldPropagateSmtpFailureForCallerToHandle()
    {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        SmtpEmailSender sender = new SmtpEmailSender(mailSender, "no-reply@sportmeet.local");
        EmailMessage message = new EmailMessage("guest@example.com", "Subject", "Body");
        doThrow(new MailSendException("SMTP is unavailable")).when(mailSender).send(any(SimpleMailMessage.class));

        assertThatThrownBy(() -> sender.send(message)).isInstanceOf(MailSendException.class);
    }
}
