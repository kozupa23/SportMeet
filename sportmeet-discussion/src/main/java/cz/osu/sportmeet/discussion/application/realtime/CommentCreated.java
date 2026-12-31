package cz.osu.sportmeet.discussion.application.realtime;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.discussion.application.dto.CommentView;
import org.jspecify.annotations.NullMarked;

/**
 * A comment or a reply has been stored in the discussion of an event. It is published inside the transaction that
 * stores the comment, so a listener has to wait for the commit before telling anyone.
 *
 * @param eventId      event whose discussion the comment belongs to
 * @param discussionId discussion of the event
 * @param comment      the comment as the reading use case returns it; its text must not get into a log
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record CommentCreated(Long eventId, Long discussionId, CommentView comment)
{
    /**
     * Checks that all values were provided.
     *
     * @author Radek Smiga
     * @since 0.1.0
     */
    public CommentCreated
    {
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(discussionId, "discussionId must not be null");
        Preconditions.checkNotNull(comment, "comment must not be null");
    }
}
