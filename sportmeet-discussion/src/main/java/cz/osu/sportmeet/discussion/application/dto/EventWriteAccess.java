package cz.osu.sportmeet.discussion.application.dto;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.api.access.EventSummary;
import org.jspecify.annotations.NullMarked;

/**
 * Permission to contribute to the discussion of an event, together with the identity of the contributor.
 *
 * @param event  event whose discussion the user may contribute to
 * @param userId identifier of the contributing user
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record EventWriteAccess(EventSummary event, Long userId)
{
    /**
     * Creates the permission.
     *
     * @param event  event whose discussion the user may contribute to
     * @param userId identifier of the contributing user
     * @author Radek Smiga
     * @since 0.1.0
     */
    public EventWriteAccess
    {
        Preconditions.checkNotNull(event, "event must not be null");
        Preconditions.checkNotNull(userId, "userId must not be null");
    }
}
