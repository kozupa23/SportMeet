package cz.osu.sportmeet.event.api;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.api.PageResponse;
import cz.osu.sportmeet.event.api.dto.EventSummaryResponse;
import cz.osu.sportmeet.event.application.EventListFacade;
import cz.osu.sportmeet.event.domain.AttendanceFilter;
import cz.osu.sportmeet.event.domain.EventStatus;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.OffsetDateTime;

/**
 * REST endpoints for group and personal event overviews.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@RestController
public final class EventListController
{
    private final EventListFacade facade;

    /**
     * Initializes the event overview controller.
     */
    public EventListController(EventListFacade facade)
    {
        this.facade = Preconditions.checkNotNull(facade);
    }

    /**
     * Returns a page of events in the specified group.
     */
    @GetMapping("/api/v1/groups/{groupId}/events")
    public ResponseEntity<PageResponse<EventSummaryResponse>> listGroupEvents(@PathVariable Long groupId, Principal principal,
                                                                              @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
                                                                              @RequestParam(required = false) EventStatus status,
                                                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
                                                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
                                                                              @RequestParam(name = "attendance", required = false) AttendanceFilter attendance)
    {
        Preconditions.checkNotNull(groupId);

        return list(principal, groupId, page, size, status, from, to, attendance);
    }

    /**
     * Returns a page of events across the current user's active memberships.
     */
    @GetMapping("/api/v1/users/me/events")
    public ResponseEntity<PageResponse<EventSummaryResponse>> listMyEvents(Principal principal,
                                                                           @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
                                                                           @RequestParam(required = false) EventStatus status,
                                                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
                                                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
                                                                           @RequestParam(name = "attendance", required = false) AttendanceFilter attendance)
    {
        return list(principal, null, page, size, status, from, to, attendance);
    }

    private ResponseEntity<PageResponse<EventSummaryResponse>> list(Principal principal, @Nullable Long groupId, int page, int size,
                                                                    @Nullable EventStatus status, @Nullable OffsetDateTime from, @Nullable OffsetDateTime to, @Nullable AttendanceFilter attendance)
    {
        Preconditions.checkNotNull(principal);
        var result = facade.list(principal.getName(), groupId, page, size, status, from, to, attendance);

        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(PageResponse.from(result, item ->
                new EventSummaryResponse(item.id(), item.groupId(), item.groupName(), item.title(), item.place(), item.startsAt(),
                        item.endsAt(), item.registrationDeadline(), item.status(), item.capacityLimit(), item.totalGoing(), item.myResponse())));
    }
}
