package cz.osu.sportmeet.discussion.api;

import cz.osu.sportmeet.common.api.PageResponse;
import cz.osu.sportmeet.common.application.PageResult;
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
import cz.osu.sportmeet.user.api.lookup.UserSummary;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests conversion of an event discussion and of its new comments into the REST representation.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class DiscussionApiMapperTest
{
    @Test
    void mapsDiscussionWithTimesInUtc()
    {
        ThreadSummary thread = new ThreadSummary(7L, "Transport", new UserSummary(3L, "Petr"),
                OffsetDateTime.parse("2026-12-20T18:05:00+01:00"));

        EventDiscussionResponse response = DiscussionApiMapper.toResponse(new EventDiscussion(12L, "Training", null,
                new PageResult<>(List.of(thread), 1, 2, 3, 2)));

        assertThat(response.eventId()).isEqualTo(12L);
        assertThat(response.eventTitle()).isEqualTo("Training");
        assertThat(response.discussionId()).isNull();
        assertThat(response.threads().page()).isEqualTo(1);
        assertThat(response.threads().size()).isEqualTo(2);
        assertThat(response.threads().totalElements()).isEqualTo(3);
        assertThat(response.threads().totalPages()).isEqualTo(2);
        assertThat(response.threads().content()).containsExactly(new ThreadResponse(7L, "Transport",
                new AuthorResponse(3L, "Petr"), OffsetDateTime.parse("2026-12-20T17:05:00Z")));
    }

    @Test
    void mapsDiscussionOfAGroupLikeTheOneOfAnEvent()
    {
        ThreadSummary thread = new ThreadSummary(7L, "Equipment", new UserSummary(3L, "Petr"),
                OffsetDateTime.parse("2026-12-20T18:05:00+01:00"));

        GroupDiscussionResponse response = DiscussionApiMapper.toResponse(new GroupDiscussion(12L, 5L,
                new PageResult<>(List.of(thread), 1, 2, 3, 2)));

        assertThat(response).isEqualTo(new GroupDiscussionResponse(12L, 5L, new PageResponse<>(
                List.of(new ThreadResponse(7L, "Equipment", new AuthorResponse(3L, "Petr"),
                        OffsetDateTime.parse("2026-12-20T17:05:00Z"))), 1, 2, 3, 2)));
        assertThat(DiscussionApiMapper.toResponse(new GroupDiscussion(12L, null,
                new PageResult<>(List.of(), 0, 20, 0, 0))).discussionId()).isNull();
    }

    @Test
    void mapsNewThreadWithTimeInUtc()
    {
        ThreadSummary thread = new ThreadSummary(7L, "Transport", new UserSummary(3L, "Petr"),
                OffsetDateTime.parse("2026-12-20T18:05:00+01:00"));

        ThreadResponse response = DiscussionApiMapper.toResponse(thread);

        assertThat(response).isEqualTo(new ThreadResponse(7L, "Transport", new AuthorResponse(3L, "Petr"),
                OffsetDateTime.parse("2026-12-20T17:05:00Z")));
    }

    @Test
    void mapsNewCommentLikeTheListAndNamesItsPlace()
    {
        CommentView comment = new CommentView(41L, 7L, null, "Where do we meet?", new UserSummary(3L, "Petr"),
                OffsetDateTime.parse("2026-12-20T18:06:00+01:00"), 0);

        DiscussionStreamMessage message = DiscussionApiMapper.toMessage(new CommentCreated(12L, 5L, comment));

        assertThat(message.type()).isEqualTo("COMMENT_CREATED");
        assertThat(message.context()).isEqualTo(new DiscussionStreamMessage.Context("EVENT", 12L, 5L));
        assertThat(message.comment()).isEqualTo(DiscussionApiMapper.toResponse(comment));
    }

    @Test
    void mapsNewReplyWithItsDirectParent()
    {
        CommentView reply = new CommentView(42L, 7L, 41L, "Here", new UserSummary(3L, "Petr"),
                OffsetDateTime.parse("2026-12-20T18:07:00+01:00"), 0);

        DiscussionStreamMessage message = DiscussionApiMapper.toMessage(new CommentCreated(12L, 5L, reply));

        assertThat(message.type()).isEqualTo("REPLY_CREATED");
        assertThat(message.comment()).isEqualTo(DiscussionApiMapper.toResponse(reply));
        assertThat(message.comment().parentId()).isEqualTo(41L);
    }

    @Test
    void mapsCommentsWithTimesInUtc()
    {
        CommentView comment = new CommentView(41L, 7L, null, "Where do we meet?", new UserSummary(3L, "Petr"),
                OffsetDateTime.parse("2026-12-20T18:06:00+01:00"), 2);

        CommentPageResponse response = DiscussionApiMapper.toResponse(new CommentPage(List.of(comment), null));

        assertThat(response.nextCursor()).isNull();
        assertThat(response.content()).containsExactly(new CommentResponse(41L, 7L, null, "Where do we meet?",
                new AuthorResponse(3L, "Petr"), OffsetDateTime.parse("2026-12-20T17:06:00Z"), 2));
    }
}
