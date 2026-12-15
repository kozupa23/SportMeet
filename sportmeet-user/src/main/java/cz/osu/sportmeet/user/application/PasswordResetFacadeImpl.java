package cz.osu.sportmeet.user.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.user.api.recovery.InvalidResetTokenException;
import cz.osu.sportmeet.user.api.recovery.PasswordResetCompleted;
import cz.osu.sportmeet.user.api.recovery.PasswordResetFacade;
import cz.osu.sportmeet.user.api.recovery.PasswordResetIssued;
import cz.osu.sportmeet.user.application.validation.UserValidator;
import cz.osu.sportmeet.user.domain.UserState;
import cz.osu.sportmeet.user.persistence.entity.PasswordResetToken;
import cz.osu.sportmeet.user.persistence.entity.User;
import cz.osu.sportmeet.user.persistence.repository.PasswordResetTokenRepository;
import cz.osu.sportmeet.user.persistence.repository.UserRepository;
import org.jspecify.annotations.NullMarked;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Implements the email-based, one-time password recovery flow.
 * Recovery events are published in the transaction and dispatched after commit.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Service
public class PasswordResetFacadeImpl implements PasswordResetFacade
{
    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final UserValidator userValidator;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher events;
    private final Duration tokenLifetime;

    /**
     * Wires the recovery use case to account persistence and events.
     *
     * @param userRepository  user persistence
     * @param tokenRepository recovery credential persistence
     * @param userValidator   shared account password and email validation
     * @param passwordEncoder configured password encoder
     * @param events          publisher used for post-commit notifications
     * @param lifetime        configured token lifetime
     */
    public PasswordResetFacadeImpl(UserRepository userRepository, PasswordResetTokenRepository tokenRepository,
                                   UserValidator userValidator, PasswordEncoder passwordEncoder,
                                   ApplicationEventPublisher events,
                                   @Value("${sportmeet.password-reset.token-ttl:PT30M}") Duration lifetime)
    {
        this.userRepository = Preconditions.checkNotNull(userRepository, "userRepository must not be null");
        this.tokenRepository = Preconditions.checkNotNull(tokenRepository, "tokenRepository must not be null");
        this.userValidator = Preconditions.checkNotNull(userValidator, "userValidator must not be null");
        this.passwordEncoder = Preconditions.checkNotNull(passwordEncoder, "passwordEncoder must not be null");
        this.events = Preconditions.checkNotNull(events, "events must not be null");
        this.tokenLifetime = Preconditions.checkNotNull(lifetime, "lifetime must not be null");
        Preconditions.checkArgument(!lifetime.isNegative() && !lifetime.isZero()
                        && lifetime.compareTo(Duration.ofHours(1)) <= 0,
                "Reset token lifetime must be between zero and one hour");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void requestReset(String email)
    {
        Preconditions.checkNotNull(email, "email must not be null");
        String normalized = userValidator.normalizeEmail(email);
        var existing = userRepository.findByEmail(normalized);
        if (existing.isEmpty())
        {
            return;
        }

        User user = userRepository.findByIdForUpdate(existing.orElseThrow().getId()).orElseThrow();
        if (!user.isValid() || user.getState() != UserState.ACTIVE
                || !normalized.equals(user.getEmail()))
        {
            return;
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        tokenRepository.revokeOutstanding(user.getId(), now);
        String rawToken = PasswordResetTokens.generate();
        tokenRepository.saveAndFlush(PasswordResetToken.issue(user.getId(),
                PasswordResetTokens.digest(rawToken), user.getCredentialsVersion(), now, now.plus(tokenLifetime)));

        // The raw token is never persisted. Email is delivered only after successful commit.
        events.publishEvent(new PasswordResetIssued(user.getEmail(), rawToken));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void reset(String token, String newPassword, String confirmation)
    {
        Preconditions.checkNotNull(newPassword, "newPassword must not be null");
        Preconditions.checkNotNull(confirmation, "confirmation must not be null");
        String digest = PasswordResetTokens.digest(token);
        userValidator.validatePassword(newPassword);
        InvalidInputException.check(newPassword.equals(confirmation), "Passwords do not match.");

        // Always acquire the account row before the credential row: issuance follows the same order.
        PasswordResetToken candidate = tokenRepository.findByTokenHash(digest)
                .orElseThrow(InvalidResetTokenException::new);
        User user = userRepository.findByIdForUpdate(candidate.getUserId())
                .orElseThrow(InvalidResetTokenException::new);
        PasswordResetToken locked = tokenRepository.findByTokenHashForUpdate(digest)
                .orElseThrow(InvalidResetTokenException::new);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        if (!locked.isUsableAt(now) || !locked.getUserId().equals(user.getId())
                || locked.getCredentialsVersion() != user.getCredentialsVersion()
                || !user.isValid() || user.getState() != UserState.ACTIVE)
        {
            throw new InvalidResetTokenException();
        }
        InvalidInputException.check(!passwordEncoder.matches(newPassword, user.getPasswordHash()),
                "The new password must differ from the current password.");

        locked.consume(now);
        user.resetPassword(passwordEncoder.encode(newPassword), now);
        // Publishes exactly one PASSWORD_RESET history event in this database transaction.
        userRepository.saveAndFlush(user);
        tokenRepository.revokeOutstanding(user.getId(), now);
        events.publishEvent(new PasswordResetCompleted(user.getLogin(), now));
    }
}
