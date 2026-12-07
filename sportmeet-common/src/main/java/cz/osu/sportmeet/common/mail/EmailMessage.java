package cz.osu.sportmeet.common.mail;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.application.TextInput;
import org.jspecify.annotations.NullMarked;

import java.util.regex.Pattern;

/**
 * Immutable plain-text email message shared across domain modules.
 * Validation disallows control characters in SMTP headers to prevent header injection.
 * The message is intentionally not tied to an existing application user.
 *
 * @param recipient destination email address
 * @param subject   message subject without line breaks
 * @param body      plain-text message body
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record EmailMessage(String recipient, String subject, String body)
{
    private static final Pattern EMAIL_ADDRESS_PATTERN =
            Pattern.compile("^[^\\s@<>]+@[^\\s@<>]+$");
    private static final int MAX_SUBJECT_LENGTH = 255;
    private static final int MAX_BODY_LENGTH = 50000;

    /**
     * Constructs a validated message. The recipient may be an unregistered person.
     *
     * @param recipient destination email address
     * @param subject   single-line subject
     * @param body      plain-text body
     * @throws IllegalArgumentException if headers or body contain invalid characters or exceed size limits
     */
    public EmailMessage
    {
        recipient = validatedAddress(recipient);
        Preconditions.checkNotNull(subject, "subject must not be null");
        Preconditions.checkNotNull(body, "body must not be null");
        Preconditions.checkArgument(!subject.isBlank() && subject.length() <= MAX_SUBJECT_LENGTH
                && !TextInput.containsControlCharacter(subject, false)
                && TextInput.hasVisibleCharacter(subject), "Invalid email subject");
        Preconditions.checkArgument(!body.isBlank() && body.length() <= MAX_BODY_LENGTH
                && !TextInput.containsControlCharacter(body, true)
                && TextInput.hasVisibleCharacter(body), "Invalid email body");
    }

    /**
     * Omits recipient and content from accidental log rendering.
     * Message bodies may contain one-time recovery secrets.
     *
     * @return redacted description
     */
    @Override
    public String toString()
    {
        return "EmailMessage[recipient=<redacted>, subject=<redacted>, body=<redacted>]";
    }

    /**
     * Validates an SMTP address for use in a header. This is intentionally a bounded safety
     * check rather than a complete RFC email-address grammar.
     *
     * @param address address to check, including a configured sender address
     * @return the unchanged, validated address
     * @throws IllegalArgumentException when the address is empty, oversized or contains unsafe characters
     */
    public static String validatedAddress(String address)
    {
        Preconditions.checkNotNull(address, "address must not be null");
        Preconditions.checkArgument(address.length() <= 254 && !address.isBlank()
                && !TextInput.containsControlCharacter(address, false)
                && EMAIL_ADDRESS_PATTERN.matcher(address).matches(), "Invalid email address");

        return address;
    }
}
