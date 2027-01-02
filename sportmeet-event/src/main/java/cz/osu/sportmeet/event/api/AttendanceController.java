package cz.osu.sportmeet.event.api;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.api.dto.AttendanceDetailResponse;
import cz.osu.sportmeet.event.api.dto.AttendanceRequest;
import cz.osu.sportmeet.event.api.dto.AttendanceUpdateResponse;
import cz.osu.sportmeet.event.api.dto.ParticipantResponse;
import cz.osu.sportmeet.event.application.AttendanceFacade;
import jakarta.validation.Valid;
import org.jspecify.annotations.NullMarked;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

/**
 * REST endpoints for attendance at one occurrence.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@RestController
@RequestMapping("/api/v1/groups/{groupId}/events/{eventId}/attendance")
public final class AttendanceController
{
    private final AttendanceFacade facade;

    /**
     * Initializes the controller.
     *
     * @param facade attendance contract
     */
    public AttendanceController(AttendanceFacade facade)
    {
        this.facade = Preconditions.checkNotNull(facade, "facade must not be null");
    }

    /**
     * Returns the authorized overview.
     */
    @GetMapping
    public ResponseEntity<AttendanceDetailResponse> getAttendance(@PathVariable Long groupId, @PathVariable Long eventId, Principal principal)
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(principal, "principal must not be null");
        var result = facade.getAttendance(principal.getName(), groupId, eventId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new AttendanceDetailResponse(
                result.eventId(), result.myResponse(), result.myRespondedAt(), result.totalGoing(), result.capacityLimit(),
                result.participants().stream().map(p -> new ParticipantResponse(p.userId(), p.displayName())).toList()));
    }

    /**
     * Records the session user's response.
     */
    @PutMapping("/me")
    public ResponseEntity<AttendanceUpdateResponse> respond(@PathVariable Long groupId, @PathVariable Long eventId,
                                                            @Valid @RequestBody AttendanceRequest request, Principal principal)
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(request, "request must not be null");
        Preconditions.checkNotNull(principal, "principal must not be null");
        var result = facade.respond(principal.getName(), groupId, eventId,
                Preconditions.checkNotNull(request.response(), "response must not be null"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new AttendanceUpdateResponse(
                result.eventId(), result.response(), result.respondedAt(), result.totalGoing(), result.capacityLimit()));
    }
}
