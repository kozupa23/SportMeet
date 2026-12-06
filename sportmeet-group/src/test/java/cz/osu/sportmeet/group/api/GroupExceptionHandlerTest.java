package cz.osu.sportmeet.group.api;

import cz.osu.sportmeet.group.application.exception.MemberNotFoundException;
import cz.osu.sportmeet.group.application.exception.MemberNotRemovableException;
import cz.osu.sportmeet.group.application.exception.MembershipAlreadyEndedException;
import cz.osu.sportmeet.group.persistence.entity.Group;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests mapping of group failures to Problem Details responses.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class GroupExceptionHandlerTest
{
    @Test
    void concurrencyFailureIsConflict()
    {
        ResponseEntity<ProblemDetail> response = new GroupExceptionHandler()
                .concurrencyFailure(new ObjectOptimisticLockingFailureException(Group.class, 1L));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        ProblemDetail body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.getTitle()).isEqualTo("Group modified concurrently");
        assertThat(body.getDetail()).isEqualTo("The group was changed in the meantime. Reload it and try again.");
    }

    @Test
    void unknownMemberIsNotFound()
    {
        ResponseEntity<ProblemDetail> response = new GroupExceptionHandler()
                .memberNotFound(new MemberNotFoundException());

        assertProblem(response, HttpStatus.NOT_FOUND, "Member not found", "The user is not a member of the group.");
    }

    @Test
    void endedMembershipIsConflict()
    {
        ResponseEntity<ProblemDetail> response = new GroupExceptionHandler()
                .membershipAlreadyEnded(new MembershipAlreadyEndedException());

        assertProblem(response, HttpStatus.CONFLICT, "Membership already ended", "The membership has already ended.");
    }

    @Test
    void notRemovableMemberIsConflictWithExceptionMessage()
    {
        GroupExceptionHandler handler = new GroupExceptionHandler();

        assertProblem(handler.memberNotRemovable(MemberNotRemovableException.owner()), HttpStatus.CONFLICT,
                "Member cannot be removed", "The group owner cannot be removed.");
        assertProblem(handler.memberNotRemovable(MemberNotRemovableException.role()), HttpStatus.CONFLICT,
                "Member cannot be removed", "Members with this role cannot be removed.");
    }

    @Test
    void typeMismatchDetailDependsOnParameter()
    {
        GroupExceptionHandler handler = new GroupExceptionHandler();

        assertProblem(handler.invalidNumber(mismatch("userId")), HttpStatus.BAD_REQUEST, "Invalid group request",
                "User identifier must be a number.");
        assertProblem(handler.invalidNumber(mismatch("id")), HttpStatus.BAD_REQUEST, "Invalid group request",
                "Group identifier must be a number.");
        assertProblem(handler.invalidNumber(mismatch("page")), HttpStatus.BAD_REQUEST, "Invalid group request",
                "Paging parameters must be numbers.");
        assertProblem(handler.invalidNumber(mismatch("size")), HttpStatus.BAD_REQUEST, "Invalid group request",
                "Paging parameters must be numbers.");
    }

    private static MethodArgumentTypeMismatchException mismatch(String name)
    {
        return new MethodArgumentTypeMismatchException("abc", Long.class, name, null, null);
    }

    private static void assertProblem(ResponseEntity<ProblemDetail> response, HttpStatus status, String title,
                                      String detail)
    {
        assertThat(response.getStatusCode()).isEqualTo(status);
        ProblemDetail body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.getTitle()).isEqualTo(title);
        assertThat(body.getDetail()).isEqualTo(detail);
    }
}
