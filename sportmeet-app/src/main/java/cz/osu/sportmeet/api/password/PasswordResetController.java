package cz.osu.sportmeet.api.password;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.user.api.recovery.PasswordResetFacade;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.jspecify.annotations.NullMarked;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public account recovery endpoints. No response discloses account existence.
 * CSRF is enforced by Spring Security on both operations.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@RestController
@RequestMapping("/api/v1/auth")
public final class PasswordResetController
{
    public static final int REQUEST_RETRY_SECONDS = 3600;
    public static final int COMPLETION_RETRY_SECONDS = 300;
    private final PasswordResetFacade passwordResetFacade;
    private final PasswordResetRateLimiter rateLimiter;

    /**
     * Initializes the controller and abuse-protection dependencies.
     *
     * @param passwordResetFacade account recovery use case
     * @param rateLimiter         backend request limiter
     */
    public PasswordResetController(PasswordResetFacade passwordResetFacade,
                                   PasswordResetRateLimiter rateLimiter)
    {
        this.passwordResetFacade = Preconditions.checkNotNull(passwordResetFacade);
        this.rateLimiter = Preconditions.checkNotNull(rateLimiter);
    }

    /**
     * Initiates recovery without revealing whether the address is registered.
     *
     * @param request        submitted email address
     * @param servletRequest direct HTTP client connection
     * @return HTTP 202 regardless of account existence
     */
    @PostMapping("/password-reset-requests")
    public ResponseEntity<Void> requestReset(@Valid @RequestBody PasswordResetRequest request,
                                             HttpServletRequest servletRequest)
    {
        Preconditions.checkNotNull(request, "request must not be null");
        Preconditions.checkNotNull(servletRequest, "servletRequest must not be null");
        if (!rateLimiter.allowRequestIp(servletRequest.getRemoteAddr()))
        {
            return limited(REQUEST_RETRY_SECONDS);
        }
        String email = request.email().strip().toLowerCase(java.util.Locale.ROOT);
        if (rateLimiter.allowRequestEmail(email))
        {
            passwordResetFacade.requestReset(email);
        }

        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).build();
    }

    /**
     * Atomically consumes a recovery credential without creating a login session.
     *
     * @param request        token and confirmed replacement password
     * @param servletRequest direct HTTP client connection
     * @return HTTP 204 on success, without revealing credential material
     */
    @PostMapping("/password-reset")
    public ResponseEntity<Void> complete(@Valid @RequestBody CompletePasswordResetRequest request,
                                         HttpServletRequest servletRequest)
    {
        Preconditions.checkNotNull(request, "request must not be null");
        Preconditions.checkNotNull(servletRequest, "servletRequest must not be null");
        if (!rateLimiter.allowCompletionIp(servletRequest.getRemoteAddr()))
        {
            return limited(COMPLETION_RETRY_SECONDS);
        }
        passwordResetFacade.reset(request.token(), request.newPassword(), request.confirmation());

        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private static ResponseEntity<Void> limited(int retrySeconds)
    {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After",
                Integer.toString(retrySeconds)).cacheControl(CacheControl.noStore()).build();
    }
}
