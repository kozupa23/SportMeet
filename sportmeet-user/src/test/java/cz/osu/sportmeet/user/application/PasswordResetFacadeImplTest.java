package cz.osu.sportmeet.user.application;

import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.user.api.recovery.InvalidResetTokenException;
import cz.osu.sportmeet.user.api.recovery.PasswordResetCompleted;
import cz.osu.sportmeet.user.api.recovery.PasswordResetIssued;
import cz.osu.sportmeet.user.application.validation.UserValidator;
import cz.osu.sportmeet.user.domain.UserHistoryAttribute;
import cz.osu.sportmeet.user.persistence.entity.PasswordResetToken;
import cz.osu.sportmeet.user.persistence.entity.User;
import cz.osu.sportmeet.user.persistence.repository.PasswordResetTokenRepository;
import cz.osu.sportmeet.user.persistence.repository.UserRepository;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of account recovery, without SMTP or database infrastructure.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class PasswordResetFacadeImplTest
{
    private final UserRepository users = mock(UserRepository.class);
    private final PasswordResetTokenRepository tokens = mock(PasswordResetTokenRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final PasswordResetFacadeImpl facade = new PasswordResetFacadeImpl(users, tokens,
            new UserValidator(), encoder, events, Duration.ofMinutes(30));

    @Test
    void unknownEmailNeverIssuesACredential()
    {
        facade.requestReset("NOT-REGISTERED@example.com");

        verify(users).findByEmail("not-registered@example.com");
        verifyNoInteractions(tokens, encoder, events);
    }

    @Test
    void currentEmailReceivesOneTimeTokenOnlyAfterPersistenceWasRequested()
    {
        User user = user();
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(users.findByIdForUpdate(1L)).thenReturn(Optional.of(user));

        facade.requestReset(user.getEmail());

        verify(tokens).revokeOutstanding(eq(1L), any());
        verify(tokens).saveAndFlush(any(PasswordResetToken.class));
        verify(events).publishEvent(any(PasswordResetIssued.class));
    }

    @Test
    void successfulResetRegistersSingleRedactedHistoryEvent()
    {
        User user = user();
        String rawToken = PasswordResetTokens.generate();
        String hash = PasswordResetTokens.digest(rawToken);
        PasswordResetToken credential = PasswordResetToken.issue(1L, hash, 0,
                OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1),
                OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(25));
        when(tokens.findByTokenHash(hash)).thenReturn(Optional.of(credential));
        when(tokens.findByTokenHashForUpdate(hash)).thenReturn(Optional.of(credential));
        when(users.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(encoder.encode("Replacement-123!")).thenReturn("replacement-hash");

        facade.reset(rawToken, "Replacement-123!", "Replacement-123!");

        assertThat(user.getPasswordHash()).isEqualTo("replacement-hash");
        assertThat(user.getCredentialsVersion()).isEqualTo(1);
        assertThat(credential.getConsumedAt()).isNotNull();
        assertThat(user.getDomainEvents()).singleElement().satisfies(event ->
        {
            assertThat(event.attribute()).isEqualTo(UserHistoryAttribute.PASSWORD_RESET);
            assertThat(event.oldValue()).isNull();
            assertThat(event.newValue()).isNull();
        });
        verify(users).saveAndFlush(user);
        verify(events).publishEvent(any(PasswordResetCompleted.class));
    }

    @Test
    void expiredTokenNeverModifiesUser()
    {
        User user = user();
        String raw = PasswordResetTokens.generate();
        String hash = PasswordResetTokens.digest(raw);
        PasswordResetToken credential = PasswordResetToken.issue(1L, hash, 0,
                OffsetDateTime.now(ZoneOffset.UTC).minusHours(1),
                OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1));
        when(tokens.findByTokenHash(hash)).thenReturn(Optional.of(credential));
        when(tokens.findByTokenHashForUpdate(hash)).thenReturn(Optional.of(credential));
        when(users.findByIdForUpdate(1L)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> facade.reset(raw, "Replacement-123!", "Replacement-123!"))
                .isInstanceOf(InvalidResetTokenException.class);
        assertThat(user.getPasswordHash()).isEqualTo("original-hash");
        verify(users, never()).saveAndFlush(any());
        verifyNoInteractions(events);
    }

    @Test
    void samePasswordAndMismatchedConfirmationAreRejected()
    {
        String raw = PasswordResetTokens.generate();
        assertThatThrownBy(() -> facade.reset(raw, "Replacement-123!", "Different-123!"))
                .isInstanceOf(InvalidInputException.class);

        User user = user();
        String hash = PasswordResetTokens.digest(raw);
        PasswordResetToken credential = PasswordResetToken.issue(1L, hash, 0,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(30));
        when(tokens.findByTokenHash(hash)).thenReturn(Optional.of(credential));
        when(tokens.findByTokenHashForUpdate(hash)).thenReturn(Optional.of(credential));
        when(users.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(encoder.matches("Replacement-123!", "original-hash")).thenReturn(true);

        assertThatThrownBy(() -> facade.reset(raw, "Replacement-123!", "Replacement-123!"))
                .isInstanceOf(InvalidInputException.class);
        verify(users, never()).saveAndFlush(any());
        verifyNoInteractions(events);
    }

    private static User user()
    {
        User user = User.create("runner", "Runner", "runner@example.com", "original-hash",
                OffsetDateTime.now(ZoneOffset.UTC));
        ReflectionTestUtils.setField(user, "id", 1L);

        return user;
    }
}
