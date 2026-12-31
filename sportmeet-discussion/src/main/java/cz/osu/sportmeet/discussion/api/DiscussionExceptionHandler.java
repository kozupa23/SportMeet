package cz.osu.sportmeet.discussion.api;

import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionCommentNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionEventNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionSignedOutException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionThreadNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException;
import org.jspecify.annotations.NullMarked;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Maps discussion failures to stable REST Problem Details responses.
 * Only typed, client-caused exceptions are translated; anything else stays an HTTP 500.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@RestControllerAdvice(assignableTypes = {EventDiscussionController.class, EventDiscussionStreamController.class,
        GroupDiscussionController.class})
public final class DiscussionExceptionHandler
{
    private static final String INVALID_REQUEST = "Invalid discussion request";

    /**
     * Rejects a signed-in user whose account is no longer active.
     *
     * @param exception inactive user failure
     * @return HTTP 403 Problem Details response
     */
    @ExceptionHandler(DiscussionUserInactiveException.class)
    public ResponseEntity<ProblemDetail> inactiveUser(DiscussionUserInactiveException exception)
    {
        return problem(HttpStatus.FORBIDDEN, "User account not active", exception.getMessage());
    }

    /**
     * Rejects a user who signed out while the request was running, in the same way as a request without a session.
     *
     * @param exception ended sign-in
     * @return HTTP 401 response without a body
     * @author Radek Smiga
     * @since 0.1.0
     */
    @ExceptionHandler(DiscussionSignedOutException.class)
    public ResponseEntity<Void> signedOut(DiscussionSignedOutException exception)
    {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }

    /**
     * Rejects reading or contributing by a user who is not a member of a public group.
     *
     * @param exception missing permission
     * @return HTTP 403 Problem Details response
     */
    @ExceptionHandler(DiscussionAccessDeniedException.class)
    public ResponseEntity<ProblemDetail> accessDenied(DiscussionAccessDeniedException exception)
    {
        return problem(HttpStatus.FORBIDDEN, "Operation not allowed", exception.getMessage());
    }

    /**
     * Reports a missing, invalidated or hidden group.
     *
     * @param exception group lookup failure
     * @return HTTP 404 Problem Details response
     */
    @ExceptionHandler(DiscussionGroupNotFoundException.class)
    public ResponseEntity<ProblemDetail> groupNotFound(DiscussionGroupNotFoundException exception)
    {
        return problem(HttpStatus.NOT_FOUND, "Group not found", exception.getMessage());
    }

    /**
     * Reports a missing or invalidated event, or an event of another group.
     *
     * @param exception event lookup failure
     * @return HTTP 404 Problem Details response
     */
    @ExceptionHandler(DiscussionEventNotFoundException.class)
    public ResponseEntity<ProblemDetail> eventNotFound(DiscussionEventNotFoundException exception)
    {
        return problem(HttpStatus.NOT_FOUND, "Event not found", exception.getMessage());
    }

    /**
     * Reports an event or a group without a valid discussion, into which nothing can be written.
     *
     * @param exception discussion lookup failure
     * @return HTTP 404 Problem Details response
     * @author Radek Smiga
     * @since 0.1.0
     */
    @ExceptionHandler(DiscussionNotFoundException.class)
    public ResponseEntity<ProblemDetail> discussionNotFound(DiscussionNotFoundException exception)
    {
        return problem(HttpStatus.NOT_FOUND, "Discussion not found", exception.getMessage());
    }

    /**
     * Reports a missing or invalidated thread, or a thread of another discussion.
     *
     * @param exception thread lookup failure
     * @return HTTP 404 Problem Details response
     */
    @ExceptionHandler(DiscussionThreadNotFoundException.class)
    public ResponseEntity<ProblemDetail> threadNotFound(DiscussionThreadNotFoundException exception)
    {
        return problem(HttpStatus.NOT_FOUND, "Thread not found", exception.getMessage());
    }

    /**
     * Reports a missing or invalidated parent comment, or a comment of another thread.
     *
     * @param exception comment lookup failure
     * @return HTTP 404 Problem Details response
     */
    @ExceptionHandler(DiscussionCommentNotFoundException.class)
    public ResponseEntity<ProblemDetail> commentNotFound(DiscussionCommentNotFoundException exception)
    {
        return problem(HttpStatus.NOT_FOUND, "Comment not found", exception.getMessage());
    }

    /**
     * Returns the violated rule; messages of {@link InvalidInputException} never contain submitted values.
     *
     * @param exception invalid request
     * @return HTTP 400 Problem Details response
     */
    @ExceptionHandler(InvalidInputException.class)
    public ResponseEntity<ProblemDetail> invalidInput(InvalidInputException exception)
    {
        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, exception.getMessage());
    }

    /**
     * Rejects a request body that cannot be read: missing, not a JSON object, or with an unknown property.
     * The message of the exception may quote the submitted data, so it is not used.
     *
     * @param exception unreadable body
     * @return HTTP 400 Problem Details response
     * @author Radek Smiga
     * @since 0.1.0
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> unreadableBody(HttpMessageNotReadableException exception)
    {
        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, "Request body is invalid.");
    }

    /**
     * Rejects a URL value that is not a number, without echoing it.
     *
     * @param exception type mismatch of a request parameter or path variable
     * @return HTTP 400 Problem Details response
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> invalidNumber(MethodArgumentTypeMismatchException exception)
    {
        String detail = switch (exception.getName())
        {
            case "page", "size" -> "Paging parameters must be numbers.";
            default -> "Identifiers must be numbers.";
        };

        return problem(HttpStatus.BAD_REQUEST, INVALID_REQUEST, detail);
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String title, String detail)
    {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);

        return ResponseEntity.status(status).body(problem);
    }
}
