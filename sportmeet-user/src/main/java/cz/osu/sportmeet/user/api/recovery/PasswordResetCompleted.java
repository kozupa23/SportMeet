package cz.osu.sportmeet.user.api.recovery;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.NullMarked;

import java.time.OffsetDateTime;

/**
 * A committed password reset requiring physical session cleanup.
 * Sessions must additionally be checked against the credential revision on every request.
 *
 * @param login       normalized login of recovered account
 * @param completedAt time of successful reset
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record PasswordResetCompleted(String login, OffsetDateTime completedAt)
{
    /**
     * Checks that an account identifier was provided.
     */
    public PasswordResetCompleted
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(completedAt, "completedAt must not be null");
    }
}
