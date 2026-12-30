package cz.osu.sportmeet.discussion.application.realtime;

/**
 * What a discussion belongs to. It keeps the streams of different kinds of discussions apart even when their
 * identifiers are equal.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
public enum DiscussionContextType
{
    /** Discussion of one sports event. */
    EVENT
}
