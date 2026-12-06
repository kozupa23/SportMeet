package cz.osu.sportmeet.common.mail;

import org.jspecify.annotations.NullMarked;

/**
 * Technical port for sending transactional email independently of any SMTP implementation.
 * Domain modules decide when to send a message and which recipient and content to use.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public interface EmailSender
{
    /**
     * Sends an email to the requested address. A successful return only confirms acceptance
     * by the configured mail transport, not delivery to the recipient's mailbox.
     *
     * @param message validated outbound message
     * @throws RuntimeException if the mail transport fails
     */
    void send(EmailMessage message);
}
