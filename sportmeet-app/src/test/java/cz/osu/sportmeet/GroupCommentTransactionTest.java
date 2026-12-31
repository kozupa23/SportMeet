package cz.osu.sportmeet;

import cz.osu.sportmeet.discussion.application.DiscussionFacade;
import cz.osu.sportmeet.discussion.application.dto.CommentView;
import cz.osu.sportmeet.discussion.application.realtime.DiscussionStreams;
import cz.osu.sportmeet.group.application.GroupFacade;
import cz.osu.sportmeet.group.application.dto.CreateGroupInput;
import cz.osu.sportmeet.support.DiscussionTestData;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import cz.osu.sportmeet.user.persistence.entity.User;
import cz.osu.sportmeet.user.persistence.repository.UserRepository;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * A comment or reply of a group that was already inserted is rolled back when the rest of the use case fails. A stored
 * one is not announced to open discussions, because they only belong to events until US-07-09.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest
@ActiveProfiles("test")
class GroupCommentTransactionTest
{
    @Autowired
    private GroupFacade groupFacade;

    @Autowired
    private DiscussionFacade discussionFacade;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private UserLookupFacade userLookupFacade;

    @MockitoSpyBean
    private DiscussionStreams streams;

    private String login = "";
    private long groupId;
    private long threadId;
    private long parentId;

    @BeforeEach
    void createThread()
    {
        login = "rollback" + UUID.randomUUID().toString().replace("-", "");
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Long authorId = userRepository.saveAndFlush(
                User.create(login, "Author", login + "@example.com", "encoded", now)).getId();
        groupId = groupFacade.createGroup(login, new CreateGroupInput("Rollback", null, null)).id();
        DiscussionTestData data = new DiscussionTestData(jdbcTemplate);
        threadId = data.thread(data.discussionOfGroup(groupId), authorId, "Equipment", now);
        parentId = data.comment(threadId, null, authorId, "Parent", now);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void failureAfterTheInsertRollsBackTheComment(boolean reply)
    {
        IllegalStateException failure = new IllegalStateException("Simulated failure after the insert");
        AtomicReference<@Nullable Integer> commentsInsideTransaction = new AtomicReference<>();
        doAnswer(invocation ->
        {
            commentsInsideTransaction.set(commentCount());
            throw failure;
        }).when(userLookupFacade).findUserSummaries(anySet());

        assertThatThrownBy(() -> contribute(reply)).isSameAs(failure);

        // Only the parent inserted by the test remains.
        assertThat(commentsInsideTransaction.get()).isEqualTo(2);
        assertThat(commentCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void storedCommentIsNotAnnounced(boolean reply)
    {
        CommentView created = contribute(reply);

        assertThat(created.parentId()).isEqualTo(reply ? parentId : null);
        assertThat(commentCount()).isEqualTo(2);
        verify(streams, never()).onCommentCreated(any());
    }

    private CommentView contribute(boolean reply)
    {
        return reply
                ? discussionFacade.createGroupReply(login, groupId, threadId, parentId, "Me")
                : discussionFacade.createGroupComment(login, groupId, threadId, "Who?");
    }

    @Nullable
    private Integer commentCount()
    {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_DISCUSSION_COMMENT WHERE THREAD_ID = ?",
                Integer.class, threadId);
    }
}
