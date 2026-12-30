package cz.osu.sportmeet.discussion.api.dto;

import org.jspecify.annotations.NullMarked;

/**
 * Message sent to an open discussion when a comment or a reply has been stored.
 *
 * @param type    {@code COMMENT_CREATED} for a top-level comment, {@code REPLY_CREATED} for a reply
 * @param context discussion the comment belongs to
 * @param comment the comment in the same shape as in the list of comments
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record DiscussionStreamMessage(String type, Context context, CommentResponse comment)
{
    /**
     * Discussion and its owner.
     *
     * @param type         kind of the owner, {@code EVENT} for a discussion of an event
     * @param eventId      event identifier
     * @param discussionId discussion identifier
     * @author Radek Smiga
     * @since 0.1.0
     */
    public record Context(String type, Long eventId, Long discussionId)
    {
    }
}
