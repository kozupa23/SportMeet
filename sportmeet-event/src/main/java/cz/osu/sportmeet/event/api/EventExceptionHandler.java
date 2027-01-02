package cz.osu.sportmeet.event.api;

import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.event.application.exception.EventNotFoundException;
import cz.osu.sportmeet.group.api.access.EventActorInactiveException;
import cz.osu.sportmeet.group.api.access.EventGroupAccessDeniedException;
import cz.osu.sportmeet.group.api.access.EventGroupNotFoundException;
import org.jspecify.annotations.NullMarked;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Maps expected event operation failures to safe HTTP Problem Details.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@RestControllerAdvice(assignableTypes = {EventController.class, AttendanceController.class, EventListController.class})
public final class EventExceptionHandler
{
    /**
     * Reports business validation failures.
     *
     * @param exception invalid event input
     * @return HTTP 400 response
     */
    @ExceptionHandler(InvalidInputException.class)
    public ResponseEntity<ProblemDetail> invalidInput(InvalidInputException exception)
    {
        return problem(HttpStatus.BAD_REQUEST, "Invalid event data", exception.getMessage());
    }

    /**
     * Reports malformed or incomplete event requests without disclosing submitted values.
     *
     * @return HTTP 400 response
     */
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ProblemDetail> invalidRequest()
    {
        return problem(HttpStatus.BAD_REQUEST, "Invalid event request", "Event request failed validation.");
    }

    /**
     * Reports an unavailable or hidden group.
     *
     * @param exception missing or hidden group
     * @return HTTP 404 response
     */
    @ExceptionHandler(EventGroupNotFoundException.class)
    public ResponseEntity<ProblemDetail> groupNotFound(EventGroupNotFoundException exception)
    {
        return problem(HttpStatus.NOT_FOUND, "Group not found", exception.getMessage());
    }

    /**
     * Reports insufficient group permissions.
     *
     * @param exception insufficient permission
     * @return HTTP 403 response
     */
    @ExceptionHandler(EventGroupAccessDeniedException.class)
    public ResponseEntity<ProblemDetail> accessDenied(EventGroupAccessDeniedException exception)
    {
        return problem(HttpStatus.FORBIDDEN, "Operation not allowed", exception.getMessage());
    }

    /**
     * Reports an inactive user account.
     *
     * @param exception inactive user
     * @return HTTP 403 response
     */
    @ExceptionHandler(EventActorInactiveException.class)
    public ResponseEntity<ProblemDetail> inactiveUser(EventActorInactiveException exception)
    {
        return problem(HttpStatus.FORBIDDEN, "User account not active", exception.getMessage());
    }

    /**
     * Reports optimistic conflicts with concurrent changes to the group or membership.
     *
     * @param exception concurrency failure
     * @return HTTP 409 response
     */
    @ExceptionHandler(ConcurrencyFailureException.class)
    public ResponseEntity<ProblemDetail> conflict(ConcurrencyFailureException exception)
    {
        return problem(HttpStatus.CONFLICT, "Group modified concurrently", "Please retry the operation.");
    }

    /**
     * Reports an unavailable event without revealing its existence in another group.
     *
     * @param exception unavailable event
     * @return HTTP 404 response
     */
    @ExceptionHandler(EventNotFoundException.class)
    public ResponseEntity<ProblemDetail> eventNotFound(EventNotFoundException exception)
    {
        return problem(HttpStatus.NOT_FOUND, "Event not found", exception.getMessage());
    }

    /**
     * Maps an attendance business conflict to a stable error code.
     */
    @ExceptionHandler(cz.osu.sportmeet.event.application.exception.AttendanceConflictException.class)
    public ResponseEntity<ProblemDetail> attendanceConflict(cz.osu.sportmeet.event.application.exception.AttendanceConflictException exception)
    {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
        body.setTitle("Attendance conflict");
        body.setProperty("code", exception.getCode());

        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String title, String detail)
    {
        ProblemDetail detailBody = ProblemDetail.forStatusAndDetail(status, detail);
        detailBody.setTitle(title);

        return ResponseEntity.status(status).body(detailBody);
    }
}
