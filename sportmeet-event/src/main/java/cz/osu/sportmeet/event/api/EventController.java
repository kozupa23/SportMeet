package cz.osu.sportmeet.event.api;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.api.dto.CreateEventRequest;
import cz.osu.sportmeet.event.api.dto.EventDetailResponse;
import cz.osu.sportmeet.event.api.dto.EventResponse;
import cz.osu.sportmeet.event.application.EventFacade;
import cz.osu.sportmeet.event.application.dto.CreatedEvent;
import cz.osu.sportmeet.event.application.dto.EventDetail;
import jakarta.validation.Valid;
import org.jspecify.annotations.NullMarked;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.security.Principal;

/**
 * REST API for creating and reading sports events in an existing group.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@RestController
@RequestMapping("/api/v1/groups/{groupId}/events")
public final class EventController
{
    private final EventFacade eventFacade;

    /**
     * Initializes event REST endpoints.
     *
     * @param eventFacade application contract for event operations
     */
    public EventController(EventFacade eventFacade)
    {
        this.eventFacade = Preconditions.checkNotNull(eventFacade, "eventFacade must not be null");
    }

    /**
     * Creates one event for an authorized organizer in a valid group.
     *
     * @param groupId   organizing group
     * @param request   validated event data
     * @param principal authenticated user from the session
     * @return HTTP 201 and the created event with a resource location
     */
    @PostMapping
    public ResponseEntity<EventResponse> createEvent(@PathVariable Long groupId,
                                                     @Valid @RequestBody CreateEventRequest request,
                                                     Principal principal)
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(request, "request must not be null");
        Preconditions.checkNotNull(principal, "principal must not be null");
        CreatedEvent created = eventFacade.createEvent(principal.getName(), groupId, EventApiMapper.toInput(request));

        return ResponseEntity.created(URI.create("/api/v1/groups/" + groupId + "/events/" + created.id()))
                .body(EventApiMapper.toResponse(created));
    }

    /**
     * Returns the current detail of an event to an active group member.
     *
     * @param groupId   group identifier
     * @param eventId   event identifier
     * @param principal authenticated user from the session
     * @return HTTP 200 with the current event detail
     */
    @GetMapping("/{eventId}")
    public ResponseEntity<EventDetailResponse> getEventDetail(@PathVariable Long groupId, @PathVariable Long eventId, Principal principal)
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(principal, "principal must not be null");
        EventDetail detail = eventFacade.getEventDetail(principal.getName(), groupId, eventId);

        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(EventApiMapper.toResponse(detail));
    }
}
