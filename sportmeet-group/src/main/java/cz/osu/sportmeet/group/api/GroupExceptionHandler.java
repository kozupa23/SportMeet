package cz.osu.sportmeet.group.api;

import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.group.application.exception.AlreadyMemberException;
import cz.osu.sportmeet.group.application.exception.ConcurrentGroupModificationException;
import cz.osu.sportmeet.group.application.exception.GroupAccessDeniedException;
import cz.osu.sportmeet.group.application.exception.GroupNotFoundException;
import cz.osu.sportmeet.group.application.exception.InactiveUserException;
import cz.osu.sportmeet.group.application.exception.MemberNotFoundException;
import cz.osu.sportmeet.group.application.exception.MemberNotRemovableException;
import cz.osu.sportmeet.group.application.exception.MembershipAlreadyEndedException;
import cz.osu.sportmeet.group.application.exception.UnknownUserException;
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
 * Maps group operation failures to stable REST Problem Details responses.
 * Only typed, client-caused exceptions are translated; anything else stays an HTTP 500.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@RestControllerAdvice(assignableTypes = {GroupController.class, CurrentUserGroupsController.class})
public final class GroupExceptionHandler
{
    /**
     * Rejects a signed-in user whose account is no longer active.
     *
     * @param exception inactive user failure
     * @return HTTP 403 Problem Details response
     */
    @ExceptionHandler(InactiveUserException.class)
    public ResponseEntity<ProblemDetail> inactiveUser(InactiveUserException exception)
    {
        return problem(HttpStatus.FORBIDDEN, "User account not active", exception.getMessage());
    }

    /**
     * Rejects an operation by a user who may see the group but lacks the required role.
     *
     * @param exception missing permission
     * @return HTTP 403 Problem Details response
     */
    @ExceptionHandler(GroupAccessDeniedException.class)
    public ResponseEntity<ProblemDetail> accessDenied(GroupAccessDeniedException exception)
    {
        return problem(HttpStatus.FORBIDDEN, "Operation not allowed", exception.getMessage());
    }

    /**
     * Reports a change based on an outdated version of the group, or a concurrent change.
     *
     * @param exception optimistic locking failure
     * @return HTTP 409 Problem Details response
     */
    @ExceptionHandler(ConcurrentGroupModificationException.class)
    public ResponseEntity<ProblemDetail> concurrentModification(ConcurrentGroupModificationException exception)
    {
        return problem(HttpStatus.CONFLICT, "Group modified concurrently", exception.getMessage());
    }

    /**
     * Reports a conflict detected only when the transaction commits, for example the version check forced by
     * adding a member. It is answered exactly like a conflict detected earlier in the facade.
     *
     * @param exception concurrency failure raised at commit
     * @return HTTP 409 Problem Details response
     */
    @ExceptionHandler(ConcurrencyFailureException.class)
    public ResponseEntity<ProblemDetail> concurrencyFailure(ConcurrencyFailureException exception)
    {
        return concurrentModification(new ConcurrentGroupModificationException(exception));
    }

    /**
     * Reports a missing, invalidated or hidden group; the cases are indistinguishable on purpose.
     *
     * @param exception group lookup failure
     * @return HTTP 404 Problem Details response
     */
    @ExceptionHandler(GroupNotFoundException.class)
    public ResponseEntity<ProblemDetail> groupNotFound(GroupNotFoundException exception)
    {
        return problem(HttpStatus.NOT_FOUND, "Group not found", exception.getMessage());
    }

    /**
     * Reports that the user to add does not exist or is not active; the login is never echoed.
     *
     * @param exception user lookup failure
     * @return HTTP 404 Problem Details response
     */
    @ExceptionHandler(UnknownUserException.class)
    public ResponseEntity<ProblemDetail> unknownUser(UnknownUserException exception)
    {
        return problem(HttpStatus.NOT_FOUND, "User not found", exception.getMessage());
    }

    /**
     * Reports an attempt to add a user who is already an active member.
     *
     * @param exception duplicate membership failure
     * @return HTTP 409 Problem Details response
     */
    @ExceptionHandler(AlreadyMemberException.class)
    public ResponseEntity<ProblemDetail> alreadyMember(AlreadyMemberException exception)
    {
        return problem(HttpStatus.CONFLICT, "Already a member", exception.getMessage());
    }

    /**
     * Returns the violated business rule; messages of {@link InvalidInputException} never contain submitted values.
     *
     * @param exception invalid group data
     * @return HTTP 400 Problem Details response
     */
    @ExceptionHandler(InvalidInputException.class)
    public ResponseEntity<ProblemDetail> invalidInput(InvalidInputException exception)
    {
        return problem(HttpStatus.BAD_REQUEST, "Invalid group data", exception.getMessage());
    }

    /**
     * Rejects missing fields, malformed JSON, unknown properties and unknown enum values
     * without echoing submitted values.
     *
     * @return HTTP 400 Problem Details response
     */
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ProblemDetail> invalidRequest()
    {
        return problem(HttpStatus.BAD_REQUEST, "Invalid group data", "Group data failed validation.");
    }

    /**
     * Rejects a URL value that is not a number: non-numeric paging parameters, for example
     * {@code /api/v1/users/me/groups?page=abc}, a group identifier such as {@code /api/v1/groups/abc}, or a member
     * identifier such as {@code /api/v1/groups/1/members/abc}.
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
            case "userId" -> "User identifier must be a number.";
            default -> "Group identifier must be a number.";
        };

        return problem(HttpStatus.BAD_REQUEST, "Invalid group request", detail);
    }

    /**
     * Reports a user who has no valid membership in the group; the group itself is visible to the caller.
     *
     * @param exception member lookup failure
     * @return HTTP 404 Problem Details response
     */
    @ExceptionHandler(MemberNotFoundException.class)
    public ResponseEntity<ProblemDetail> memberNotFound(MemberNotFoundException exception)
    {
        return problem(HttpStatus.NOT_FOUND, "Member not found", exception.getMessage());
    }

    /**
     * Reports an attempt to remove a member whose membership has already ended.
     *
     * @param exception repeated removal failure
     * @return HTTP 409 Problem Details response
     */
    @ExceptionHandler(MembershipAlreadyEndedException.class)
    public ResponseEntity<ProblemDetail> membershipAlreadyEnded(MembershipAlreadyEndedException exception)
    {
        return problem(HttpStatus.CONFLICT, "Membership already ended", exception.getMessage());
    }

    /**
     * Reports an attempt to remove the group owner or a member whose role may not be removed.
     *
     * @param exception protected member failure
     * @return HTTP 409 Problem Details response
     */
    @ExceptionHandler(MemberNotRemovableException.class)
    public ResponseEntity<ProblemDetail> memberNotRemovable(MemberNotRemovableException exception)
    {
        return problem(HttpStatus.CONFLICT, "Member cannot be removed", exception.getMessage());
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String title, String detail)
    {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);

        return ResponseEntity.status(status).body(problem);
    }
}
