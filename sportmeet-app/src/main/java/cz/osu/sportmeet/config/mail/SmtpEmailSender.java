package cz.osu.sportmeet.config.mail;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.mail.EmailMessage;
import cz.osu.sportmeet.common.mail.EmailSender;
import org.jspecify.annotations.NullMarked;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * SMTP adapter for transactional email. SMTP credentials and TLS settings are configured
 * outside the application code. No message bodies or secrets are logged.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Component
public final class SmtpEmailSender implements EmailSender
{
    private final JavaMailSender mailSender;
    private final String senderAddress;

    /**
     * Creates the SMTP adapter with a validated, configured sender address.
     *
     * @param mailSender    Spring's SMTP client
     * @param senderAddress configured From address
     */
    public SmtpEmailSender(JavaMailSender mailSender, @Value("${sportmeet.mail.from}") String senderAddress)
    {
        this.mailSender = Preconditions.checkNotNull(mailSender, "mailSender must not be null");
        this.senderAddress = EmailMessage.validatedAddress(senderAddress);
    }

    /**
     * Sends a single plain-text message. Transport exceptions propagate to the caller
     * so that the calling use case can apply its failure and retry policy.
     *
     * @param message validated outbound email
     */
    @Override
    public void send(EmailMessage message)
    {
        Preconditions.checkNotNull(message, "message must not be null");

        SimpleMailMessage smtpMessage = new SimpleMailMessage();
        smtpMessage.setFrom(senderAddress);
        smtpMessage.setTo(message.recipient());
        smtpMessage.setSubject(message.subject());
        smtpMessage.setText(message.body());
        mailSender.send(smtpMessage);
    }
}
