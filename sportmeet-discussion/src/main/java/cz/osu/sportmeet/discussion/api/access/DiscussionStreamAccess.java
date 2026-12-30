package cz.osu.sportmeet.discussion.api.access;

import org.jspecify.annotations.NullMarked;

/**
 * Public contract of the discussion module for ending open discussion streams. A stream is authenticated only when
 * it opens, so whoever ends a session has to end the streams of its user as well.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public interface DiscussionStreamAccess
{
    /**
     * Ends all open streams of a user. A browser that is still signed in elsewhere simply connects again.
     * The call does not wait until the connections are really closed, but nothing more is sent to them.
     *
     * @param login login of the user
     */
    void closeStreams(String login);
}
