package cz.osu.sportmeet.config;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.discussion.api.access.DiscussionStreamAccess;
import cz.osu.sportmeet.user.api.recovery.PasswordResetCompleted;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.LogoutSuccessEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Ends the discussion streams of a user whose session has ended. A stream is authenticated only when it opens, so it
 * would otherwise go on receiving comments. If the cleanup fails, a stream still ends after its lifetime.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@Slf4j
@NullMarked
@Component
public class DiscussionStreamCleanup
{
    private final DiscussionStreamAccess streams;

    /**
     * Creates the listener.
     *
     * @param streams open discussion streams
     */
    public DiscussionStreamCleanup(DiscussionStreamAccess streams)
    {
        this.streams = Preconditions.checkNotNull(streams, "streams must not be null");
    }

    /**
     * Ends the streams after a logout. The session is already invalidated by then, so the browser cannot connect
     * again with it.
     *
     * @param event signed-out user
     */
    @EventListener
    public void onLogout(LogoutSuccessEvent event)
    {
        Preconditions.checkNotNull(event, "event must not be null");

        closeStreams(event.getAuthentication().getName());
    }

    /**
     * Ends the streams after a committed password reset, which also ends all sessions of the user.
     *
     * @param event recovered account
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPasswordResetCompleted(PasswordResetCompleted event)
    {
        Preconditions.checkNotNull(event, "event must not be null");

        closeStreams(event.login());
    }

    private void closeStreams(String login)
    {
        try
        {
            streams.closeStreams(login);
        } catch (RuntimeException exception)
        {
            log.warn("Discussion streams of a user could not be closed ({}).", exception.getClass().getName());
        }
    }
}
