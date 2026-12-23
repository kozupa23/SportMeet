package cz.osu.sportmeet.event.application;

import cz.osu.sportmeet.event.application.dto.CreateEventInput;
import cz.osu.sportmeet.event.application.dto.CreatedEvent;
import cz.osu.sportmeet.event.application.dto.EventDetail;
import cz.osu.sportmeet.event.application.exception.EventNotFoundException;
import org.jspecify.annotations.NullMarked;

/**
 * Application use cases for sports events.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public interface EventFacade
{
    /**
     * Creates one planned event in a group where the authenticated user is authorized to organize events.
     *
     * @param login   authenticated user's login
     * @param groupId organizing group's identifier
     * @param input   submitted event data
     * @return newly persisted event
     */
    CreatedEvent createEvent(String login, Long groupId, CreateEventInput input);

    /**
     * Returns the current detail of a valid event to an authorized group member.
     *
     * @param login   authenticated user login
     * @param groupId group identifier
     * @param eventId event identifier
     * @return current event detail
     * @throws EventNotFoundException if the event is unavailable
     */
    EventDetail getEventDetail(String login, Long groupId, Long eventId);
}
