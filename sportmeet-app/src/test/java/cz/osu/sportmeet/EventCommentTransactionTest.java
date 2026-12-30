package cz.osu.sportmeet;

import cz.osu.sportmeet.discussion.application.DiscussionFacade;
import cz.osu.sportmeet.group.application.GroupFacade;
import cz.osu.sportmeet.group.application.dto.CreateGroupInput;
import cz.osu.sportmeet.support.DiscussionTestData;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import cz.osu.sportmeet.user.persistence.entity.User;
import cz.osu.sportmeet.user.persistence.repository.UserRepository;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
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
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.doAnswer;

/**
 * A comment or reply that was already inserted is rolled back when the rest of the use case fails, so a client
 * that got an error never finds it stored.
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

    @MockitoSpyBean
    private UserLookupFacade userLookupFacade;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void failureAfterTheInsertRollsBackTheComment(boolean reply)
    {
        String login = "rollback" + UUID.randomUUID().toString().replace("-", "");
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Long authorId = userRepository.saveAndFlush(
                User.create(login, "Author", login + "@example.com", "encoded", now)).getId();
        Long groupId = groupFacade.createGroup(login, new CreateGroupInput("Rollback", null, null)).id();
        DiscussionTestData data = new DiscussionTestData(jdbcTemplate);
        long eventId = data.event(groupId, authorId, "Training");
        long threadId = data.thread(data.eventDiscussion(eventId, authorId), authorId, "Transport", now);
        long parentId = data.comment(threadId, null, authorId, "Parent", now);
        IllegalStateException failure = new IllegalStateException("Simulated failure after the insert");
        AtomicReference<@Nullable Integer> commentsInsideTransaction = new AtomicReference<>();
        doAnswer(invocation ->
        {
            commentsInsideTransaction.set(commentCount(threadId));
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
        assertThat(commentCount(threadId)).isEqualTo(1);
    }

    @Nullable
    private Integer commentCount(long threadId)
    {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_DISCUSSION_COMMENT WHERE THREAD_ID = ?",
                Integer.class, threadId);
    }
}
