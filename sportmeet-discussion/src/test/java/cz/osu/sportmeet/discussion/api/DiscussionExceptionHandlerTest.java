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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests mapping of discussion failures to Problem Details responses.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class DiscussionExceptionHandlerTest
{
    private final DiscussionExceptionHandler handler = new DiscussionExceptionHandler();

    @Test
    void inactiveUserIsForbidden()
    {
        assertProblem(handler.inactiveUser(new DiscussionUserInactiveException()), HttpStatus.FORBIDDEN,
                "User account not active", "The user account is not active.");
    }

    @Test
    void endedSignInLooksLikeAMissingOne()
    {
        ResponseEntity<Void> response = handler.signedOut(new DiscussionSignedOutException());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).isNull();
    }

    @Test
    void deniedAccessIsForbidden()
    {
        assertProblem(handler.accessDenied(DiscussionAccessDeniedException.forReading()), HttpStatus.FORBIDDEN,
                "Operation not allowed", "You are not allowed to read this discussion.");
        assertProblem(handler.accessDenied(DiscussionAccessDeniedException.forContributing()), HttpStatus.FORBIDDEN,
                "Operation not allowed", "You are not allowed to contribute to this discussion.");
    }

    @Test
    void unknownGroupIsNotFound()
    {
        assertProblem(handler.groupNotFound(new DiscussionGroupNotFoundException()), HttpStatus.NOT_FOUND,
                "Group not found", "Group not found.");
    }

    @Test
    void unknownEventIsNotFound()
    {
        assertProblem(handler.eventNotFound(new DiscussionEventNotFoundException()), HttpStatus.NOT_FOUND,
                "Event not found", "Event not found.");
    }

    @Test
    void missingDiscussionIsNotFound()
    {
        assertProblem(handler.discussionNotFound(new DiscussionNotFoundException()), HttpStatus.NOT_FOUND,
                "Discussion not found", "Discussion not found.");
    }

    @Test
    void unreadableBodyIsBadRequestWithoutEchoingIt()
    {
        HttpMessageNotReadableException exception = mock(HttpMessageNotReadableException.class);
        when(exception.getMessage()).thenReturn("Unexpected value 'secret'");

        assertProblem(handler.unreadableBody(exception), HttpStatus.BAD_REQUEST, "Invalid discussion request",
                "Request body is invalid.");
    }

    @Test
    void unknownThreadIsNotFound()
    {
        assertProblem(handler.threadNotFound(new DiscussionThreadNotFoundException()), HttpStatus.NOT_FOUND,
                "Thread not found", "Thread not found.");
    }

    @Test
    void unknownCommentIsNotFound()
    {
        assertProblem(handler.commentNotFound(new DiscussionCommentNotFoundException()), HttpStatus.NOT_FOUND,
                "Comment not found", "Comment not found.");
    }

    @Test
    void invalidInputKeepsItsMessage()
    {
        assertProblem(handler.invalidInput(new InvalidInputException("Page is too large.")), HttpStatus.BAD_REQUEST,
                "Invalid discussion request", "Page is too large.");
    }

    @ParameterizedTest
    @CsvSource({
            "page, Paging parameters must be numbers.",
            "size, Paging parameters must be numbers.",
            "groupId, Identifiers must be numbers.",
            "eventId, Identifiers must be numbers."})
    void nonNumericValueIsBadRequest(String parameter, String detail)
    {
        MethodArgumentTypeMismatchException exception = mock(MethodArgumentTypeMismatchException.class);
        when(exception.getName()).thenReturn(parameter);

        assertProblem(handler.invalidNumber(exception), HttpStatus.BAD_REQUEST, "Invalid discussion request",
                detail);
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
