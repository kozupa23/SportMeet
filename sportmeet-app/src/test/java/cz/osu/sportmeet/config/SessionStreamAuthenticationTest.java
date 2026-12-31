package cz.osu.sportmeet.config;

import cz.osu.sportmeet.user.api.authentication.UserAuthenticationFacade;
import cz.osu.sportmeet.user.api.authentication.UserCredentials;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.session.MapSession;
import org.springframework.session.MapSessionRepository;

import java.security.Principal;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests what ends a sign-in in the eyes of a stream that is being opened.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class SessionStreamAuthenticationTest
{
    private static final String LOGIN = "runner";
    private static final Principal PRINCIPAL = UsernamePasswordAuthenticationToken.authenticated(
            new SportMeetPrincipal(new UserCredentials(LOGIN, "hash", true, 3)), null, List.of());

    private final MapSessionRepository sessions = new MapSessionRepository(new HashMap<>());
    private final UserAuthenticationFacade users = mock(UserAuthenticationFacade.class);
    private final SessionStreamAuthentication authentication = new SessionStreamAuthentication(sessions, users);
    private final MapSession session = sessions.createSession();

    @BeforeEach
    void signIn()
    {
        sessions.save(session);
        when(users.findByLogin(LOGIN)).thenReturn(Optional.of(new UserCredentials(LOGIN, "hash", true, 3)));
    }

    @Test
    void storedSessionWithCurrentCredentialsIsValid()
    {
        assertThat(authentication.isStillValid(PRINCIPAL, session.getId())).isTrue();
    }

    @Test
    void deletedSessionIsNotValid()
    {
        sessions.deleteById(session.getId());

        assertThat(authentication.isStillValid(PRINCIPAL, session.getId())).isFalse();
    }

    /**
     * The session may still be stored at that moment.
     */
    @Test
    void changedPasswordEndsTheSignIn()
    {
        when(users.findByLogin(LOGIN)).thenReturn(Optional.of(new UserCredentials(LOGIN, "new-hash", true, 4)));

        assertThat(authentication.isStillValid(PRINCIPAL, session.getId())).isFalse();
    }

    @Test
    void blockedOrMissingAccountIsNotValid()
    {
        when(users.findByLogin(LOGIN)).thenReturn(Optional.of(new UserCredentials(LOGIN, "hash", false, 3)));
        assertThat(authentication.isStillValid(PRINCIPAL, session.getId())).isFalse();

        when(users.findByLogin(LOGIN)).thenReturn(Optional.empty());
        assertThat(authentication.isStillValid(PRINCIPAL, session.getId())).isFalse();
    }

    @Test
    void unknownKindOfPrincipalIsNotValid()
    {
        assertThat(authentication.isStillValid(() -> LOGIN, session.getId())).isFalse();
    }
}
