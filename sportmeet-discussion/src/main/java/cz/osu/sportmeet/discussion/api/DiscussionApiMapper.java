package cz.osu.sportmeet.discussion.api;

import cz.osu.sportmeet.common.api.PageResponse;
import cz.osu.sportmeet.discussion.api.dto.AuthorResponse;
import cz.osu.sportmeet.discussion.api.dto.CommentPageResponse;
import cz.osu.sportmeet.discussion.api.dto.CommentResponse;
import cz.osu.sportmeet.discussion.api.dto.DiscussionStreamMessage;
import cz.osu.sportmeet.discussion.api.dto.EventDiscussionResponse;
import cz.osu.sportmeet.discussion.api.dto.GroupDiscussionResponse;
import cz.osu.sportmeet.discussion.api.dto.ThreadResponse;
import cz.osu.sportmeet.discussion.application.dto.CommentPage;
import cz.osu.sportmeet.discussion.application.dto.CommentView;
import cz.osu.sportmeet.discussion.application.dto.EventDiscussion;
import cz.osu.sportmeet.discussion.application.dto.GroupDiscussion;
import cz.osu.sportmeet.discussion.application.dto.ThreadSummary;
import cz.osu.sportmeet.discussion.application.realtime.CommentCreated;
import cz.osu.sportmeet.discussion.application.realtime.DiscussionContextType;
import cz.osu.sportmeet.user.api.lookup.UserSummary;
import org.jspecify.annotations.NullMarked;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Converts the application contract of discussions into the REST contract. Times are returned in UTC, because
 * the offset returned by the database is not guaranteed.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
final class DiscussionApiMapper
{
    private DiscussionApiMapper()
    {
    }

    static EventDiscussionResponse toResponse(EventDiscussion discussion)
    {
        return new EventDiscussionResponse(discussion.eventId(), discussion.eventTitle(), discussion.discussionId(),
                PageResponse.from(discussion.threads(), DiscussionApiMapper::toResponse));
    }

    static GroupDiscussionResponse toResponse(GroupDiscussion discussion)
    {
        return new GroupDiscussionResponse(discussion.groupId(), discussion.discussionId(),
                PageResponse.from(discussion.threads(), DiscussionApiMapper::toResponse));
    }

    static CommentPageResponse toResponse(CommentPage page)
    {
        return new CommentPageResponse(page.content().stream().map(DiscussionApiMapper::toResponse).toList(),
                page.nextCursor());
    }

    static CommentResponse toResponse(CommentView comment)
    {
        return new CommentResponse(comment.id(), comment.threadId(), comment.parentId(), comment.content(),
                toResponse(comment.author()), utc(comment.createdAt()), comment.replyCount());
    }

    static DiscussionStreamMessage toMessage(CommentCreated created)
    {
        String type = created.comment().parentId() == null ? "COMMENT_CREATED" : "REPLY_CREATED";
        DiscussionStreamMessage.Context context = new DiscussionStreamMessage.Context(
                DiscussionContextType.EVENT.name(), created.eventId(), created.discussionId());

        return new DiscussionStreamMessage(type, context, toResponse(created.comment()));
    }

    static ThreadResponse toResponse(ThreadSummary thread)
    {
        return new ThreadResponse(thread.id(), thread.title(), toResponse(thread.author()), utc(thread.createdAt()));
    }

    private static AuthorResponse toResponse(UserSummary author)
    {
        return new AuthorResponse(author.id(), author.displayName());
    }

    private static OffsetDateTime utc(OffsetDateTime time)
    {
        return time.withOffsetSameInstant(ZoneOffset.UTC);
    }
}
