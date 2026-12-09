package cz.osu.sportmeet.common.mail;

import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests validation of the shared email value object.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class EmailMessageTest
{
    @Test
    void shouldNotRevealPasswordResetSecretsInToString()
    {
        EmailMessage message = new EmailMessage("runner@example.com", "Reset", "token-secret");
        assertThat(message.toString()).doesNotContain("runner@example.com", "token-secret");
    }

    @Test
    void shouldAcceptEmailForUnregisteredRecipient()
    {
        EmailMessage message = new EmailMessage("new.member@example.com", "Invitation", "Join the group.\nOpen the link.");

        assertThat(message.recipient()).isEqualTo("new.member@example.com");
        assertThat(message.subject()).isEqualTo("Invitation");
        assertThat(message.body()).contains("\n");
    }

    @Test
    void shouldRejectHeaderInjectionInEmailAddress()
    {
        assertThatThrownBy(() -> EmailMessage.validatedAddress("member@example.com\r\nBcc: other@example.com"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectHeaderInjectionInSubject()
    {
        assertThatThrownBy(() -> new EmailMessage("member@example.com", "Welcome\r\nBcc: other@example.com", "Content"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectMalformedRecipient()
    {
        assertThatThrownBy(() -> new EmailMessage("user without address", "Subject", "Content"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectControlCharactersInBody()
    {
        assertThatThrownBy(() -> new EmailMessage("member@example.com", "Subject", "Content\u0000"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectEmptyAndExcessivelyLongContent()
    {
        assertThatThrownBy(() -> new EmailMessage("member@example.com", " ", "Content"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new EmailMessage("member@example.com", "Subject", "x".repeat(50001)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new EmailMessage("member@example.com", "x".repeat(256), "Content"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
