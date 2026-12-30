package cz.osu.sportmeet.config;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.discussion.api.access.DiscussionStreamAuthentication;
import cz.osu.sportmeet.user.api.authentication.UserAuthenticationFacade;
import org.jspecify.annotations.NullMarked;
import org.springframework.security.core.Authentication;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.stereotype.Component;

import java.security.Principal;

/**
 * Verifies a sign-in against the stored session and the current credentials. The credentials are compared as in
 * {@link CredentialsVersionFilter}, because after a password reset the sessions are deleted a little later and only
 * as a best effort.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Component
public class SessionStreamAuthentication implements DiscussionStreamAuthentication
{
    private final SessionRepository<? extends Session> sessionRepository;
    private final UserAuthenticationFacade userAuthenticationFacade;

    /**
     * Creates the verification.
     *
     * @param sessionRepository        stored sessions
     * @param userAuthenticationFacade current authentication state of accounts
     */
    public SessionStreamAuthentication(SessionRepository<? extends Session> sessionRepository,
                                       UserAuthenticationFacade userAuthenticationFacade)
    {
        this.sessionRepository = Preconditions.checkNotNull(sessionRepository, "sessionRepository must not be null");
        this.userAuthenticationFacade =
                Preconditions.checkNotNull(userAuthenticationFacade, "userAuthenticationFacade must not be null");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isStillValid(Principal principal, String sessionId)
    {
        Preconditions.checkNotNull(principal, "principal must not be null");
        Preconditions.checkNotNull(sessionId, "sessionId must not be null");

        return principal instanceof Authentication authentication
                && authentication.getPrincipal() instanceof SportMeetPrincipal user
                && sessionRepository.findById(sessionId) != null
                && userAuthenticationFacade.findByLogin(user.getUsername())
                .filter(state -> state.enabled() && state.credentialsVersion() == user.getCredentialsVersion())
                .isPresent();
    }
}
