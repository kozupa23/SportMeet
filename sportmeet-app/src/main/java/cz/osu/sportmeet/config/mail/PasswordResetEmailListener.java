package cz.osu.sportmeet.config.mail;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.mail.EmailMessage;
import cz.osu.sportmeet.common.mail.EmailSender;
import cz.osu.sportmeet.user.api.recovery.PasswordResetIssued;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.net.URI;

/**
 * Delivers reset links only after transaction commit. The configured URL is trusted,
 * never derived from an unverified Host or forwarded header. SMTP errors cannot
 * disclose account existence through the public HTTP response.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@Slf4j
@NullMarked
@Component
public class PasswordResetEmailListener
{

    private static final String LINK_PLACEHOLDER = "{link}";

    private final EmailSender sender;
    private final URI frontendUrl;
    private final String subject;
    private final String bodyTemplate;

    /**
     * Validates the configured frontend address at application startup.
     *
     * @param sender       shared transactional email service
     * @param url          configured reset page without query or fragment
     * @param subject      configured email subject
     * @param bodyTemplate configured email body with a {link} placeholder
     * @param environment  active Spring profiles
     */
    public PasswordResetEmailListener(EmailSender sender,
                                      @Value("${sportmeet.password-reset.url}") String url,
                                      @Value("${sportmeet.password-reset.email.subject}") String subject,
                                      @Value("${sportmeet.password-reset.email.body}") String bodyTemplate,
                                      Environment environment)
    {
        this.sender = Preconditions.checkNotNull(sender, "sender must not be null");
        Preconditions.checkNotNull(environment, "environment must not be null");
        this.subject = Preconditions.checkNotNull(subject, "subject must not be null");
        this.bodyTemplate = Preconditions.checkNotNull(bodyTemplate, "bodyTemplate must not be null");
        Preconditions.checkArgument(!this.subject.isBlank(), "subject must not be blank");
        Preconditions.checkArgument(this.bodyTemplate.contains(LINK_PLACEHOLDER),
                "bodyTemplate must contain " + LINK_PLACEHOLDER);
        URI parsed = URI.create(Preconditions.checkNotNull(url, "url must not be null"));
        boolean local = environment.acceptsProfiles(Profiles.of("local", "test"));
        Preconditions.checkArgument(parsed.isAbsolute() && parsed.getHost() != null
                        && parsed.getRawQuery() == null && parsed.getRawFragment() == null
                        && parsed.getRawUserInfo() == null
                        && ("https".equalsIgnoreCase(parsed.getScheme())
                        || (local && "http".equalsIgnoreCase(parsed.getScheme()))),
                "Password reset URL must be a configured HTTPS page (HTTP only in local/test)");
        frontendUrl = parsed;
    }

    /**
     * Asynchronously sends a reset link after its database transaction commits.
     * The message and secret are never logged.
     *
     * @param event delivery details available only in application memory
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPasswordResetIssued(PasswordResetIssued event)
    {
        Preconditions.checkNotNull(event, "event must not be null");
        String link = frontendUrl.toASCIIString() + "?token=" + event.token();
        EmailMessage message;
        try
        {
            message = new EmailMessage(event.email(), subject, bodyTemplate.replace(LINK_PLACEHOLDER, link));
        } catch (IllegalArgumentException exception)
        {
            log.warn("Password recovery email message validation failed: {}", exception.getMessage());

            return;
        }

        try
        {
            sender.send(message);
        } catch (Exception exception)
        {
            // Do not log the exception message: transports can expose the token.
            log.warn("Password recovery email delivery failed ({})", exception.getClass().getName());
        }
    }
}
