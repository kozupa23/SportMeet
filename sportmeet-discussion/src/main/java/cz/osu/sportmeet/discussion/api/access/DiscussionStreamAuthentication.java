package cz.osu.sportmeet.discussion.api.access;

import org.jspecify.annotations.NullMarked;

import java.security.Principal;

/**
 * Contract the discussion module needs from whoever manages sessions. A request is authenticated at its beginning,
 * but a stream outlives it, so the module asks once more when the stream is already registered. A sign-in that ended
 * in between would otherwise be missed by {@link DiscussionStreamAccess#closeStreams} as well.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public interface DiscussionStreamAuthentication
{
    /**
     * Tells whether the sign-in of a running request is still valid. The answer must come from the current stored
     * state, not from what the request loaded at its beginning.
     *
     * @param principal user of the request
     * @param sessionId session of the request
     * @return whether the session still exists and the credentials have not changed
     */
    boolean isStillValid(Principal principal, String sessionId);
}
