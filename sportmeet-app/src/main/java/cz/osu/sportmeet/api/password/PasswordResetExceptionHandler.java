package cz.osu.sportmeet.api.password;

import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.user.api.recovery.InvalidResetTokenException;
import org.jspecify.annotations.NullMarked;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Redacted public error responses for account recovery.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@RestControllerAdvice(assignableTypes = PasswordResetController.class)
public final class PasswordResetExceptionHandler
{
    /**
     * Rejects incorrect request structure without echoing passwords or tokens.
     *
     * @return generic HTTP 400 error
     */
    @ExceptionHandler({InvalidInputException.class, InvalidResetTokenException.class,
            MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ProblemDetail> badRequest()
    {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Invalid or expired recovery request.");
        detail.setTitle("Password recovery failed");

        return ResponseEntity.badRequest().body(detail);
    }
}
