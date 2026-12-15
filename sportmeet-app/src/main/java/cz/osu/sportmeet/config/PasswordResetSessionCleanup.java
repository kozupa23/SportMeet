package cz.osu.sportmeet.config;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.user.api.recovery.PasswordResetCompleted;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Physically removes sessions after reset. CredentialsVersionFilter provides
 * independent fail-closed authorization if this best-effort deletion fails.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@Slf4j
@NullMarked
@Component
public final class PasswordResetSessionCleanup
{
    private final FindByIndexNameSessionRepository<? extends Session> sessionRepository;

    /**
     * Creates the session cleanup listener.
     *
     * @param sessionRepository Spring Session lookup and deletion API
     */
    public PasswordResetSessionCleanup(FindByIndexNameSessionRepository<? extends Session> sessionRepository)
    {
        this.sessionRepository = Preconditions.checkNotNull(sessionRepository);
    }

    /**
     * Deletes sessions after a successful committed password reset.
     *
     * @param event recovered account identity
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPasswordResetCompleted(PasswordResetCompleted event)
    {
        Preconditions.checkNotNull(event, "event must not be null");
        try
        {
            sessionRepository.findByPrincipalName(event.login()).forEach((id, session) ->
            {
                if (session.getCreationTime().isBefore(event.completedAt().toInstant()))
                {
                    sessionRepository.deleteById(id);
                }
            });
        } catch (Exception exception)
        {
            log.warn("Best-effort session cleanup failed; credential revision guard remains active.");
        }
    }
}
