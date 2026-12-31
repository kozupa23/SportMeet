package cz.osu.sportmeet;

import cz.osu.sportmeet.discussion.application.DiscussionFacade;
import cz.osu.sportmeet.discussion.application.dto.CommentView;
import cz.osu.sportmeet.discussion.application.realtime.CommentCreated;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * A comment or reply that was already inserted is rolled back when the rest of the use case fails, so a client
 * that got an error never finds it stored. Open discussions learn about it only after the commit.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest
@ActiveProfiles("test")
class EventCommentTransactionTest
{
    @Autowired
    private GroupFacade groupFacade;

    @Autowired
    private DiscussionFacade discussionFacade;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoSpyBean
    private UserLookupFacade userLookupFacade;

    @MockitoSpyBean
    private DiscussionStreams streams;

    private String login = "";
    private long groupId;
    private long eventId;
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
        eventId = data.event(groupId, authorId, "Training");
        threadId = data.thread(data.eventDiscussion(eventId, authorId), authorId, "Transport", now);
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

        assertThatThrownBy(() ->
        {
            if (reply)
            {
                discussionFacade.createReply(login, groupId, eventId, threadId, parentId, "Where?");
            }
            else
            {
                discussionFacade.createComment(login, groupId, eventId, threadId, "Where?");
            }
        }).isSameAs(failure);

        // Only the parent inserted by the test remains.
        assertThat(commentsInsideTransaction.get()).isEqualTo(2);
        assertThat(commentCount()).isEqualTo(1);
        verify(streams, never()).onCommentCreated(any());
    }

    /**
     * The comment was already announced inside the transaction here, so only waiting for the commit keeps it from
     * the readers.
     */
    @Test
    void rolledBackCommentIsNotDelivered()
    {
        CommentView created = new TransactionTemplate(transactionManager).execute(status ->
        {
            status.setRollbackOnly();

            return discussionFacade.createComment(login, groupId, eventId, threadId, "Where?");
        });

        assertThat(created).isNotNull();
        assertThat(commentCount()).isEqualTo(1);
        verify(streams, never()).onCommentCreated(any());
    }

    /**
     * A reader reacts by loading data over another connection, which has to see the comment already.
     */
    @Test
    void deliveredCommentIsAlreadyVisibleToOthers()
    {
        AtomicReference<@Nullable Integer> visibleToOthers = new AtomicReference<>();
        doAnswer(invocation ->
        {
            visibleToOthers.set(CompletableFuture.supplyAsync(this::commentCount).join());

            return invocation.callRealMethod();
        }).when(streams).onCommentCreated(any());

        CommentView created = discussionFacade.createComment(login, groupId, eventId, threadId, "Where?");

        assertThat(visibleToOthers.get()).isEqualTo(2);
        ArgumentCaptor<CommentCreated> delivered = ArgumentCaptor.forClass(CommentCreated.class);
        verify(streams).onCommentCreated(delivered.capture());
        assertThat(delivered.getValue().eventId()).isEqualTo(eventId);
        assertThat(delivered.getValue().comment()).isEqualTo(created);
    }

    @Test
    void failedDeliveryKeepsTheComment()
    {
        doThrow(new IllegalStateException("Simulated failure of the delivery")).when(streams).onCommentCreated(any());

        CommentView created = discussionFacade.createComment(login, groupId, eventId, threadId, "Where?");

        assertThat(created.content()).isEqualTo("Where?");
        assertThat(commentCount()).isEqualTo(2);
    }

    @Nullable
    private Integer commentCount()
    {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_DISCUSSION_COMMENT WHERE THREAD_ID = ?",
                Integer.class, threadId);
    }
}
