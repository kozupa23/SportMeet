package cz.osu.sportmeet.event.application;

import cz.osu.sportmeet.event.application.dto.CreateEventInput;
import cz.osu.sportmeet.event.application.dto.CreatedEvent;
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
}
