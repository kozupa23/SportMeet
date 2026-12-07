package cz.osu.sportmeet.config;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.user.api.authentication.UserAuthenticationFacade;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NullMarked;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Rejects stale session principals after a password reset, even if explicit
 * Spring Session deletion fails. Database access errors fail closed.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public final class CredentialsVersionFilter extends OncePerRequestFilter
{
    private final UserAuthenticationFacade userAuthenticationFacade;

    /**
     * Creates the credential revision guard.
     *
     * @param userAuthenticationFacade current authentication state lookup
     */
    public CredentialsVersionFilter(UserAuthenticationFacade userAuthenticationFacade)
    {
        this.userAuthenticationFacade = Preconditions.checkNotNull(userAuthenticationFacade);
    }

    /**
     * Allows public authentication and recovery resources independently of stale
     * sessions, while keeping the guard on every protected endpoint.
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request)
    {
        String path = request.getRequestURI().substring(request.getContextPath().length());

        return path.equals("/api/v1/auth/csrf")
                || path.equals("/api/v1/auth/login")
                || path.equals("/api/v1/auth/password-reset-requests")
                || path.equals("/api/v1/auth/password-reset")
                || (path.equals("/api/v1/users") && "POST".equals(request.getMethod()));
    }

    /**
     * Compares an authenticated session against current account credentials.
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException
    {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken))
        {
            boolean current = authentication.getPrincipal() instanceof SportMeetPrincipal principal
                    && userAuthenticationFacade.findByLogin(principal.getUsername())
                    .filter(state -> state.enabled()
                            && state.credentialsVersion() == principal.getCredentialsVersion()).isPresent();
            if (!current)
            {
                boolean blocked = authentication.getPrincipal() instanceof SportMeetPrincipal principal
                        && userAuthenticationFacade.findByLogin(principal.getUsername())
                        .filter(state -> !state.enabled()).isPresent();
                SecurityContextHolder.clearContext();
                var session = request.getSession(false);
                if (session != null)
                {
                    session.invalidate();
                }
                response.setStatus(blocked
                        ? HttpServletResponse.SC_FORBIDDEN
                        : HttpServletResponse.SC_UNAUTHORIZED);
                if (blocked)
                {
                    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                    response.getWriter().write(
                            "{\"type\":\"about:blank\",\"title\":\"User account not active\","
                                    + "\"status\":403,\"detail\":\"User account not active.\"}");
                }
                response.setHeader("Cache-Control", "no-store");

                return;
            }
        }
        chain.doFilter(request, response);
    }
}
