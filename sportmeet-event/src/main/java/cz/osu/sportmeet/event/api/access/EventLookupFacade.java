package cz.osu.sportmeet.event.api.access;

import org.jspecify.annotations.NullMarked;

import java.util.Optional;

/**
 * Public event-module contract for finding events from other modules. It only reads.
 * It does not authorize the caller; the calling module must check access to the group itself.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public interface EventLookupFacade
{
    /**
     * Finds a technically valid event of the given group.
     *
     * @param groupId group identifier
     * @param eventId event identifier
     * @return event summary, or empty if the event does not exist, has been invalidated or belongs to another group
     */
    Optional<EventSummary> findValidEvent(Long groupId, Long eventId);
}
