package cz.osu.sportmeet.config;

import cz.osu.sportmeet.user.api.authentication.UserAuthenticationFacade;
import cz.osu.sportmeet.user.api.authentication.UserCredentials;
import jakarta.servlet.FilterChain;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Ensures changed credentials revoke sessions independently of session repository cleanup.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class CredentialsVersionFilterTest
{
    @AfterEach
    void clearContext()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsStaleSessionEvenWhenNotDeletedFromSpringSession() throws Exception
    {
        UserCredentials oldCredentials = new UserCredentials("runner", "hash", true, 0);
        SportMeetPrincipal oldPrincipal = new SportMeetPrincipal(oldCredentials);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(oldPrincipal, null, oldPrincipal.getAuthorities()));

        UserAuthenticationFacade lookup = mock(UserAuthenticationFacade.class);
        when(lookup.findByLogin("runner")).thenReturn(Optional.of(
                new UserCredentials("runner", "new-hash", true, 1)));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession();
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        new CredentialsVersionFilter(lookup).doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(request.getSession(false)).isNull();
        verify(chain, never()).doFilter(request, response);
    }
}
