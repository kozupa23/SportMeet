package cz.osu.sportmeet;

import cz.osu.sportmeet.discussion.application.DiscussionFacade;
import cz.osu.sportmeet.discussion.application.dto.CommentPage;
import cz.osu.sportmeet.discussion.application.dto.CommentView;
import cz.osu.sportmeet.discussion.application.dto.ThreadSummary;
import cz.osu.sportmeet.discussion.application.exception.DiscussionCommentNotFoundException;
import cz.osu.sportmeet.event.application.EventFacade;
import cz.osu.sportmeet.event.application.dto.CreateEventInput;
import cz.osu.sportmeet.group.application.GroupFacade;
import cz.osu.sportmeet.group.application.dto.CreateGroupInput;
import cz.osu.sportmeet.group.domain.GroupVisibility;
import cz.osu.sportmeet.group.persistence.entity.Group;
import cz.osu.sportmeet.group.persistence.repository.GroupRepository;
import cz.osu.sportmeet.support.DiscussionTestData;
import cz.osu.sportmeet.support.HttpTestSupport;
import cz.osu.sportmeet.support.SseTestClient;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies the discussion rules, reading and writing against a real PostgreSQL started by Testcontainers,
 * including the partial unique indexes H2 cannot create. Skipped when Docker is not available.
 * The class is deliberately not transactional: PostgreSQL rejects further statements of a transaction after a
 * constraint violation, and HTTP requests must see committed data.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class DiscussionPostgresTest
{
    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-12-20T18:00:00.123456Z");
    private static final int THREADS = 8;
    private static final Duration DELIVERY = Duration.ofSeconds(10);

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper mapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private GroupRepository groupRepository;

    @Autowired
    private DiscussionFacade discussionFacade;

    @Autowired
    private EventFacade eventFacade;

    @Autowired
    private GroupFacade groupFacade;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private DiscussionTestData data;
    private long authorId;
    private long groupId;
    private long eventId;

    /**
     * Creates an author, a group owned by the author and its event. Every test gets its own.
     */
    @BeforeEach
    void createOwners()
    {
        data = new DiscussionTestData(jdbcTemplate);
        authorId = data.user("Author");
        groupId = groupRepository.saveAndFlush(Group.create("Florbal Ostrava", null,
                GroupVisibility.PRIVATE, authorId, CREATED_AT)).getId();
        data.addMembership(groupId, authorId, "OWNER");
        eventId = data.event(groupId, authorId, "Training");
    }

    /**
     * Guards that the test profile did not put H2 in place and that Flyway chose the PostgreSQL migrations.
     */
    @Test
    void runsAgainstPostgresWithVendorMigration()
    {
        String product = jdbcTemplate.execute(
                (ConnectionCallback<String>) connection -> connection.getMetaData().getDatabaseProductName());
        List<String> indexes = jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE tablename = 't_discussion'", String.class);

        assertThat(product).isEqualTo("PostgreSQL");
        assertThat(indexes).contains("uq_t_discussion_event", "uq_t_discussion_group");
    }

    /**
     * An event or a group has at most one valid discussion; an invalidated one does not count.
     */
    @Test
    void eventAndGroupHaveAtMostOneValidDiscussion()
    {
        long eventDiscussionId = data.eventDiscussion(eventId, authorId);
        long groupDiscussionId = data.groupDiscussion(groupId, authorId);

        assertThatThrownBy(() -> data.eventDiscussion(eventId, authorId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_t_discussion_event");
        assertThatThrownBy(() -> data.groupDiscussion(groupId, authorId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_t_discussion_group");

        invalidateDiscussion(eventDiscussionId);
        invalidateDiscussion(groupDiscussionId);

        assertThat(data.eventDiscussion(eventId, authorId)).isNotEqualTo(eventDiscussionId);
        assertThat(data.groupDiscussion(groupId, authorId)).isNotEqualTo(groupDiscussionId);
    }

    /**
     * The rule also holds when several transactions create the discussion of the same group at once.
     */
    @Test
    void concurrentDiscussionsOfAGroupLeaveOne()
    {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Long>> attempts = new ArrayList<>();
        // Closing the executor waits until every attempt has finished.
        try (ExecutorService executor = Executors.newFixedThreadPool(THREADS))
        {
            for (int i = 0; i < THREADS; i++)
            {
                attempts.add(executor.submit(() ->
                {
                    start.await();

                    return data.groupDiscussion(groupId, authorId);
                }));
            }
            start.countDown();
        }

        List<Future<Long>> refused =
                attempts.stream().filter(attempt -> attempt.state() == Future.State.FAILED).toList();
        assertThat(refused).hasSize(THREADS - 1).allSatisfy(attempt -> assertThat(attempt.exceptionNow())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_t_discussion_group"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_DISCUSSION WHERE GROUP_ID = ?",
                Integer.class, groupId)).isEqualTo(1);
    }

    /**
     * Reading the discussion of a group relies on a member having one active membership; an ended one does not count.
     */
    @Test
    void userHasAtMostOneActiveMembershipOfAGroup()
    {
        long memberId = data.user("Member");
        data.addMembership(groupId, memberId, "MEMBER");

        assertThatThrownBy(() -> data.addMembership(groupId, memberId, "MEMBER"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_t_group_membership_active");

        data.endMembership(groupId, memberId);

        assertThatCode(() -> data.addMembership(groupId, memberId, "MEMBER")).doesNotThrowAnyException();
    }

    @Test
    void threadBelongsToAnExistingDiscussion()
    {
        assertThatThrownBy(() -> data.thread(Long.MAX_VALUE, authorId, "Thread", CREATED_AT))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_t_discussion_thread_discussion");
    }

    /**
     * Pages of threads, comments and replies are read in the order of these indexes.
     */
    @Test
    void readingIsSupportedByIndexes()
    {
        List<String> indexes = jdbcTemplate.queryForList("SELECT indexdef FROM pg_indexes WHERE tablename IN "
                + "('t_discussion_thread', 't_discussion_comment')", String.class);

        assertThat(indexes)
                .anySatisfy(index -> assertThat(index)
                        .contains("ix_t_discussion_thread_discussion", "(discussion_id, created_at, id)"))
                .anySatisfy(index -> assertThat(index)
                        .contains("ix_t_discussion_comment_thread", "(thread_id, created_at, id)"))
                .anySatisfy(index -> assertThat(index)
                        .contains("ix_t_discussion_comment_parent", "(parent_id, created_at, id)"));
    }

    /**
     * A discussion has exactly one owner and a reply stays in the thread of its parent.
     */
    @Test
    void ownerAndParentRulesAreEnforced()
    {
        String insert = "INSERT INTO T_DISCUSSION (GROUP_ID, EVENT_ID, CREATED_AT, CREATED_BY_OBJECT_ID, "
                + "CREATED_BY_OBJECT_TYPE, VERSION) VALUES (?, ?, CURRENT_TIMESTAMP, ?, 'USER', 0)";

        assertThatThrownBy(() -> jdbcTemplate.update(insert, null, null, authorId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_t_discussion_owner");
        assertThatThrownBy(() -> jdbcTemplate.update(insert, groupId, eventId, authorId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_t_discussion_owner");

        long discussionId = data.eventDiscussion(eventId, authorId);
        long firstThreadId = data.thread(discussionId, authorId, "First", CREATED_AT);
        long secondThreadId = data.thread(discussionId, authorId, "Second", CREATED_AT);
        long parentId = data.comment(firstThreadId, null, authorId, "Parent", CREATED_AT);

        assertThatThrownBy(() -> data.comment(secondThreadId, parentId, authorId, "Reply", CREATED_AT))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_t_discussion_comment_parent");
    }

    /**
     * The application rejects a blank text earlier, so only a direct insert reaches the constraint.
     */
    @Test
    void blankCommentIsRefusedByTheDatabase()
    {
        long threadId = data.thread(data.groupDiscussion(groupId, authorId), authorId, "Thread", CREATED_AT);

        for (String blank : List.of("", "   "))
        {
            assertThatThrownBy(() -> data.comment(threadId, null, authorId, blank, CREATED_AT))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_t_discussion_comment_content");
        }
    }

    /**
     * Comments created at the same microsecond are paged by identifier without gaps or repetitions.
     */
    @Test
    void cursorPagingWorksForEqualTimestamps()
    {
        long discussionId = data.eventDiscussion(eventId, authorId);
        long threadId = data.thread(discussionId, authorId, "Thread", CREATED_AT);
        List<Long> newestFirst = new ArrayList<>();
        for (int i = 0; i < 5; i++)
        {
            newestFirst.addFirst(data.comment(threadId, null, authorId, "Comment " + i, CREATED_AT));
        }
        String login = authorLogin();

        CommentPage first = comments(login, threadId, null);
        CommentPage second = comments(login, threadId, first.nextCursor());
        CommentPage third = comments(login, threadId, second.nextCursor());

        assertThat(ids(first)).containsExactlyElementsOf(newestFirst.subList(0, 2));
        assertThat(ids(second)).containsExactlyElementsOf(newestFirst.subList(2, 4));
        assertThat(ids(third)).containsExactlyElementsOf(newestFirst.subList(4, 5));
        assertThat(third.nextCursor()).isNull();
    }

    /**
     * The comments of a group are paged in the same way, top-level comments as well as replies.
     */
    @Test
    void cursorPagingWorksForTheDiscussionOfAGroup()
    {
        long threadId = data.thread(data.groupDiscussion(groupId, authorId), authorId, "Thread", CREATED_AT);
        List<Long> commentsNewestFirst = new ArrayList<>();
        List<Long> repliesNewestFirst = new ArrayList<>();
        for (int i = 0; i < 5; i++)
        {
            commentsNewestFirst.addFirst(data.comment(threadId, null, authorId, "Comment " + i, CREATED_AT));
        }
        long parentId = commentsNewestFirst.getLast();
        for (int i = 0; i < 3; i++)
        {
            repliesNewestFirst.addFirst(data.comment(threadId, parentId, authorId, "Reply " + i, CREATED_AT));
        }

        assertThat(discussionFacade.getGroupDiscussion(authorLogin(), groupId, 0, 20).threads().content())
                .extracting(ThreadSummary::id).containsExactly(threadId);
        assertThat(idsOfAllGroupPages(threadId, null)).containsExactlyElementsOf(commentsNewestFirst);
        assertThat(idsOfAllGroupPages(threadId, parentId)).containsExactlyElementsOf(repliesNewestFirst);
    }

    /**
     * Times stored with another offset are returned in UTC.
     */
    @Test
    void httpResponseUsesUtc() throws Exception
    {
        HttpTestSupport http = new HttpTestSupport(port, mapper);
        try (HttpClient member = HttpTestSupport.newClient())
        {
            String login = HttpTestSupport.uniqueLogin("member");
            http.registerAndLogin(member, login);
            data.addMembership(groupId, data.userId(login), "MEMBER");
            OffsetDateTime createdAt = OffsetDateTime.parse("2026-12-20T18:05:00+01:00");
            long discussionId = data.eventDiscussion(eventId, authorId);
            long threadId = data.thread(discussionId, authorId, "Thread", createdAt);
            data.comment(threadId, null, authorId, "Comment", createdAt);
            String discussionPath = "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion";

            JsonNode thread = ok(http, member, discussionPath).get("threads").get("content").get(0);
            JsonNode comment = ok(http, member, discussionPath + "/threads/" + threadId + "/comments")
                    .get("content").get(0);

            assertThat(thread.get("createdAt").asString()).isEqualTo("2026-12-20T17:05:00Z");
            assertThat(comment.get("createdAt").asString()).isEqualTo("2026-12-20T17:05:00Z");
        }
    }

    /**
     * Founding threads does not lock the group: parallel attempts in one discussion all succeed and the group row
     * keeps its version.
     */
    @Test
    void concurrentThreadsAreAllCreated() throws Exception
    {
        long discussionId = data.eventDiscussion(eventId, authorId);
        String login = authorLogin();
        Long versionBefore = groupVersion();

        CountDownLatch start = new CountDownLatch(1);
        List<Future<ThreadSummary>> attempts = new ArrayList<>();
        // Closing the executor waits until every attempt has finished.
        try (ExecutorService executor = Executors.newFixedThreadPool(THREADS))
        {
            for (int i = 0; i < THREADS; i++)
            {
                attempts.add(executor.submit(() ->
                {
                    start.await();

                    return discussionFacade.createThread(login, groupId, eventId, "Doprava");
                }));
            }
            start.countDown();
        }

        List<Long> threadIds = new ArrayList<>();
        for (Future<ThreadSummary> attempt : attempts)
        {
            // Fails the test with the cause when the attempt threw.
            threadIds.add(attempt.get().id());
        }

        assertThat(threadIds).hasSize(THREADS).doesNotHaveDuplicates();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM T_DISCUSSION_THREAD WHERE DISCUSSION_ID = ?", Integer.class, discussionId))
                .isEqualTo(THREADS);
        assertThat(groupVersion()).isEqualTo(versionBefore);
    }

    /**
     * Parallel attempts in the discussion of one group all succeed, each with its own thread, and the group row
     * keeps its version.
     */
    @Test
    void concurrentThreadsOfAGroupAreAllCreated() throws Exception
    {
        String login = authorLogin();
        long createdGroupId = groupFacade.createGroup(login, new CreateGroupInput("Volejbal", null, null)).id();
        String versionOfGroup = "SELECT VERSION FROM T_GROUP WHERE ID = ?";
        Long versionBefore = jdbcTemplate.queryForObject(versionOfGroup, Long.class, createdGroupId);

        CountDownLatch start = new CountDownLatch(1);
        List<Future<ThreadSummary>> attempts = new ArrayList<>();
        // Closing the executor waits until every attempt has finished.
        try (ExecutorService executor = Executors.newFixedThreadPool(THREADS))
        {
            for (int i = 0; i < THREADS; i++)
            {
                attempts.add(executor.submit(() ->
                {
                    start.await();

                    return discussionFacade.createGroupThread(login, createdGroupId, "Vybavení");
                }));
            }
            start.countDown();
        }

        List<Long> threadIds = new ArrayList<>();
        for (Future<ThreadSummary> attempt : attempts)
        {
            // Fails the test with the cause when the attempt threw.
            threadIds.add(attempt.get().id());
        }

        assertThat(threadIds).hasSize(THREADS).doesNotHaveDuplicates();
        assertThat(jdbcTemplate.queryForList("SELECT ID FROM T_DISCUSSION_THREAD WHERE DISCUSSION_ID = ?",
                Long.class, data.discussionOfGroup(createdGroupId))).containsExactlyInAnyOrderElementsOf(threadIds);
        assertThat(jdbcTemplate.queryForObject(versionOfGroup, Long.class, createdGroupId)).isEqualTo(versionBefore);
    }

    /**
     * Parallel comments in one thread are all stored with their own identifiers, and the pages return each of them
     * once, in a stable order. Neither the group nor the thread row changes.
     */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void concurrentCommentsAreAllStoredAndListedOnce() throws Exception
    {
        long threadId = data.thread(data.eventDiscussion(eventId, authorId), authorId, "Thread", CREATED_AT);
        String login = authorLogin();
        Long versionBefore = groupVersion();

        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<CommentView>> attempts = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(THREADS))
        {
            for (int i = 0; i < THREADS; i++)
            {
                attempts.add(executor.submit(() ->
                {
                    ready.countDown();
                    start.await();

                    return discussionFacade.createComment(login, groupId, eventId, threadId, "Same text");
                }));
            }
            ready.await();
            start.countDown();
        }

        List<CommentView> created = new ArrayList<>();
        for (Future<CommentView> attempt : attempts)
        {
            created.add(attempt.get());
        }
        List<CommentView> listed = new ArrayList<>();
        String cursor = null;
        do
        {
            CommentPage page = comments(login, threadId, cursor);
            listed.addAll(page.content());
            cursor = page.nextCursor();
        }
        while (cursor != null);

        assertThat(listed.stream().map(CommentView::id)).hasSize(THREADS).doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(created.stream().map(CommentView::id).toList());
        assertThat(listed).isSortedAccordingTo(Comparator
                .comparing((CommentView comment) -> comment.createdAt().toInstant())
                .thenComparing(CommentView::id).reversed());
        assertThat(groupVersion()).isEqualTo(versionBefore);
        assertThat(jdbcTemplate.queryForObject("SELECT VERSION FROM T_DISCUSSION_THREAD WHERE ID = ?",
                Long.class, threadId)).isZero();
    }

    /**
     * Parallel replies to one comment are all stored under it and do not change it.
     */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void concurrentRepliesAreAllStoredUnderTheirParent() throws Exception
    {
        long threadId = data.thread(data.eventDiscussion(eventId, authorId), authorId, "Thread", CREATED_AT);
        long parentId = data.comment(threadId, null, authorId, "Parent", CREATED_AT);
        String login = authorLogin();
        Map<String, Object> parentBefore = commentRow(parentId);

        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<CommentView>> attempts = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(THREADS))
        {
            for (int i = 0; i < THREADS; i++)
            {
                attempts.add(executor.submit(() ->
                {
                    ready.countDown();
                    start.await();

                    return discussionFacade.createReply(login, groupId, eventId, threadId, parentId, "Same text");
                }));
            }
            ready.await();
            start.countDown();
        }

        List<Long> created = new ArrayList<>();
        for (Future<CommentView> attempt : attempts)
        {
            created.add(attempt.get().id());
        }
        assertThat(created).hasSize(THREADS).doesNotHaveDuplicates();
        assertThat(ids(discussionFacade.listComments(login, groupId, eventId, threadId, parentId, null, 100)))
                .containsExactlyInAnyOrderElementsOf(created);
        assertThat(comments(login, threadId, null).content()).singleElement()
                .satisfies(parent -> assertThat(parent.replyCount()).isEqualTo(THREADS));
        assertThat(commentRow(parentId)).isEqualTo(parentBefore);
    }

    /**
     * Parallel top-level comments and then parallel replies to one of them, all in a thread of the group. Each is
     * stored once and in its place, and neither the group, the thread nor the parent changes.
     */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void concurrentContributionsToAGroupAreAllStoredInTheirPlace() throws Exception
    {
        long threadId = data.thread(data.groupDiscussion(groupId, authorId), authorId, "Thread", CREATED_AT);
        String login = authorLogin();
        Long versionBefore = groupVersion();

        List<Long> roots = storeAtOnce(() ->
                discussionFacade.createGroupComment(login, groupId, threadId, "Same text"));
        long parentId = roots.getFirst();
        Map<String, Object> parentBefore = commentRow(parentId);
        List<Long> replies = storeAtOnce(() ->
                discussionFacade.createGroupReply(login, groupId, threadId, parentId, "Same text"));

        assertThat(roots).hasSize(THREADS).doesNotHaveDuplicates();
        assertThat(replies).hasSize(THREADS).doesNotHaveDuplicates();
        assertThat(idsOfAllGroupPages(threadId, null)).containsExactlyInAnyOrderElementsOf(roots);
        assertThat(idsOfAllGroupPages(threadId, parentId)).containsExactlyInAnyOrderElementsOf(replies);
        assertThat(commentRow(parentId)).isEqualTo(parentBefore);
        assertThat(groupVersion()).isEqualTo(versionBefore);
        assertThat(jdbcTemplate.queryForObject("SELECT VERSION FROM T_DISCUSSION_THREAD WHERE ID = ?",
                Long.class, threadId)).isZero();
    }

    /**
     * The message carries the same comment as the list, including the microseconds that PostgreSQL keeps. Whoever
     * loses the membership receives nothing more.
     */
    @Test
    @Timeout(60)
    void storedCommentsAreDeliveredToMembersOnly() throws Exception
    {
        long threadId = data.thread(data.eventDiscussion(eventId, authorId), authorId, "Thread", CREATED_AT);
        String login = authorLogin();
        HttpTestSupport http = new HttpTestSupport(port, mapper);
        try (HttpClient member = HttpTestSupport.newClient())
        {
            long memberId = registerMember(http, member);
            try (SseTestClient stream = SseTestClient.open(member, port, discussionPath() + "/stream", mapper))
            {
                discussionFacade.createComment(login, groupId, eventId, threadId, "For members");

                assertThat(stream.next(DELIVERY).data().get("comment")).isEqualTo(
                        ok(http, member, discussionPath() + "/threads/" + threadId + "/comments")
                                .get("content").get(0));

                data.endMembership(groupId, memberId);
                discussionFacade.createComment(login, groupId, eventId, threadId, "No longer for the reader");

                assertThat(stream.awaitEnd(DELIVERY)).isEmpty();
            }
        }
    }

    /**
     * Parallel comments and replies of two authors in two threads arrive once each and with their own place and
     * author.
     */
    @Test
    @Timeout(60)
    void concurrentCommentsAreEachDeliveredOnce() throws Exception
    {
        long discussionId = data.eventDiscussion(eventId, authorId);
        List<Long> threadIds = List.of(data.thread(discussionId, authorId, "First", CREATED_AT),
                data.thread(discussionId, authorId, "Second", CREATED_AT));
        List<Long> parentIds = threadIds.stream()
                .map(threadId -> data.comment(threadId, null, authorId, "Parent", CREATED_AT)).toList();
        HttpTestSupport http = new HttpTestSupport(port, mapper);
        try (HttpClient member = HttpTestSupport.newClient())
        {
            long memberId = registerMember(http, member);
            List<String> logins = List.of(authorLogin(), login(memberId));
            try (SseTestClient stream = SseTestClient.open(member, port, discussionPath() + "/stream", mapper))
            {
                CountDownLatch start = new CountDownLatch(1);
                List<Future<CommentView>> attempts = new ArrayList<>();
                try (ExecutorService executor = Executors.newFixedThreadPool(THREADS))
                {
                    for (int i = 0; i < THREADS; i++)
                    {
                        String login = logins.get(i % 2);
                        int place = i / 2 % 2;
                        boolean reply = i >= THREADS / 2;
                        attempts.add(executor.submit(() ->
                        {
                            start.await();

                            return reply
                                    ? discussionFacade.createReply(login, groupId, eventId, threadIds.get(place),
                                            parentIds.get(place), "Same text")
                                    : discussionFacade.createComment(login, groupId, eventId, threadIds.get(place),
                                            "Same text");
                        }));
                    }
                    start.countDown();
                }
                List<Long> created = new ArrayList<>();
                for (Future<CommentView> attempt : attempts)
                {
                    created.add(attempt.get().id());
                }

                List<Long> delivered = new ArrayList<>();
                for (int i = 0; i < THREADS; i++)
                {
                    JsonNode comment = stream.next(DELIVERY).data().get("comment");
                    long id = comment.get("id").asLong();
                    delivered.add(id);
                    assertThat(commentRow(id)).containsEntry("thread_id", comment.get("threadId").asLong())
                            .containsEntry("parent_id", comment.get("parentId").isNull()
                                    ? null : comment.get("parentId").asLong())
                            .containsEntry("author_id", comment.get("author").get("id").asLong());
                }
                assertThat(delivered).containsExactlyInAnyOrderElementsOf(created).doesNotHaveDuplicates();

                // Anything delivered twice would arrive before the end of the stream.
                data.endMembership(groupId, memberId);
                discussionFacade.createComment(logins.getFirst(), groupId, eventId, threadIds.getFirst(), "Last");
                assertThat(stream.awaitEnd(DELIVERY)).isEmpty();
            }
        }
    }

    /**
     * A reply waits for a running invalidation of its parent and is then refused. Without the lock it would read
     * the still valid parent and be stored, because the foreign key does not look at the validity.
     */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void replyIsRefusedWhenItsParentIsBeingInvalidated() throws Exception
    {
        long threadId = data.thread(data.eventDiscussion(eventId, authorId), authorId, "Thread", CREATED_AT);
        long parentId = data.comment(threadId, null, authorId, "Parent", CREATED_AT);
        String login = authorLogin();

        try (ExecutorService executor = Executors.newSingleThreadExecutor())
        {
            Future<CommentView> reply = new TransactionTemplate(transactionManager).execute(status ->
            {
                jdbcTemplate.update("UPDATE T_DISCUSSION_COMMENT SET VALID = FALSE WHERE ID = ?", parentId);
                Future<CommentView> attempt = executor.submit(() ->
                        discussionFacade.createReply(login, groupId, eventId, threadId, parentId, "Reply"));
                awaitLockWaitOrEnd(attempt);
                assertThat(attempt.isDone()).as("the reply must wait for the invalidation").isFalse();

                return attempt;
            });

            assertThatThrownBy(() -> Objects.requireNonNull(reply).get())
                    .hasCauseInstanceOf(DiscussionCommentNotFoundException.class);
        }

        assertThat(replyCount(parentId)).isZero();
    }

    /**
     * The same holds in a group: the reply waits for the invalidation and is then refused, not stored elsewhere.
     */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void replyInAGroupIsRefusedWhenItsParentIsBeingInvalidated() throws Exception
    {
        long threadId = data.thread(data.groupDiscussion(groupId, authorId), authorId, "Thread", CREATED_AT);
        long parentId = data.comment(threadId, null, authorId, "Parent", CREATED_AT);
        String login = authorLogin();

        try (ExecutorService executor = Executors.newSingleThreadExecutor())
        {
            Future<CommentView> reply = new TransactionTemplate(transactionManager).execute(status ->
            {
                jdbcTemplate.update("UPDATE T_DISCUSSION_COMMENT SET VALID = FALSE WHERE ID = ?", parentId);
                Future<CommentView> attempt = executor.submit(() ->
                        discussionFacade.createGroupReply(login, groupId, threadId, parentId, "Reply"));
                awaitLockWaitOrEnd(attempt);
                assertThat(attempt.isDone()).as("the reply must wait for the invalidation").isFalse();

                return attempt;
            });

            assertThatThrownBy(() -> Objects.requireNonNull(reply).get())
                    .hasCauseInstanceOf(DiscussionCommentNotFoundException.class);
        }

        assertThat(jdbcTemplate.queryForList("SELECT ID FROM T_DISCUSSION_COMMENT WHERE THREAD_ID = ?", Long.class,
                threadId)).containsExactly(parentId);
    }

    /**
     * While a reply is being stored, its parent cannot be invalidated, but another reply to it does not wait.
     */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void storingAReplyBlocksInvalidationButNotOtherReplies() throws Exception
    {
        long threadId = data.thread(data.eventDiscussion(eventId, authorId), authorId, "Thread", CREATED_AT);
        long parentId = data.comment(threadId, null, authorId, "Parent", CREATED_AT);
        String login = authorLogin();

        try (ExecutorService executor = Executors.newSingleThreadExecutor())
        {
            new TransactionTemplate(transactionManager).executeWithoutResult(status ->
            {
                discussionFacade.createReply(login, groupId, eventId, threadId, parentId, "First");

                assertThatCode(() -> executor.submit(() ->
                        discussionFacade.createReply(login, groupId, eventId, threadId, parentId, "Second"))
                        .get(20, TimeUnit.SECONDS)).doesNotThrowAnyException();
                assertThatThrownBy(() -> executor.submit(() -> invalidateWithoutWaiting(parentId)).get())
                        .hasStackTraceContaining("lock timeout");
            });
        }

        assertThat(replyCount(parentId)).isEqualTo(2);
        assertThat(commentRow(parentId)).containsEntry("valid", true);
    }

    /**
     * The longest text the application accepts fits the column, also with characters outside the basic plane, and
     * the time in the answer is the stored one.
     */
    @Test
    void longestCommentIsStoredUnchanged()
    {
        long threadId = data.thread(data.eventDiscussion(eventId, authorId), authorId, "Thread", CREATED_AT);
        String login = authorLogin();

        for (String content : List.of("ž".repeat(2000), "🏐".repeat(1000)))
        {
            CommentView created = discussionFacade.createComment(login, groupId, eventId, threadId, content);

            CommentView listed = comments(login, threadId, null).content().getFirst();
            assertThat(listed.id()).isEqualTo(created.id());
            assertThat(listed.content()).isEqualTo(content);
            assertThat(listed.createdAt().toInstant()).isEqualTo(created.createdAt().toInstant());
        }
    }

    /**
     * A comment refused by the database is reported as a failure and leaves nothing behind.
     */
    @Test
    void failedCommentInsertLeavesNothing()
    {
        long threadId = data.thread(data.eventDiscussion(eventId, authorId), authorId, "Thread", CREATED_AT);
        String login = authorLogin();
        jdbcTemplate.execute("ALTER TABLE T_DISCUSSION_COMMENT "
                + "ADD CONSTRAINT CK_TEST_REFUSED_COMMENT CHECK (CONTENT <> 'refused') NOT VALID");
        try
        {
            assertThatThrownBy(() -> discussionFacade.createComment(login, groupId, eventId, threadId, "refused"))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_test_refused_comment");
            assertThat(comments(login, threadId, null).content()).isEmpty();
        }
        finally
        {
            jdbcTemplate.execute("ALTER TABLE T_DISCUSSION_COMMENT DROP CONSTRAINT CK_TEST_REFUSED_COMMENT");
        }
    }

    /**
     * An event created by the application gets one valid discussion and the database refuses a second one.
     */
    @Test
    void eventCreatedByTheApplicationHasOneDiscussion()
    {
        long createdEventId = eventFacade.createEvent(authorLogin(), groupId, eventInput("Match")).id();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM T_DISCUSSION WHERE EVENT_ID = ? AND VALID = TRUE",
                Integer.class, createdEventId)).isEqualTo(1);
        assertThatThrownBy(() -> data.eventDiscussion(createdEventId, authorId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_t_discussion_event");
    }

    /**
     * A real constraint violation while the discussion is inserted rolls the event back as well.
     */
    @Test
    void failedDiscussionInsertRollsBackTheEvent()
    {
        String login = authorLogin();
        String title = "Rollback " + UUID.randomUUID();
        // NOT VALID skips the existing rows, so only new event discussions are refused.
        jdbcTemplate.execute("ALTER TABLE T_DISCUSSION "
                + "ADD CONSTRAINT CK_TEST_NO_EVENT_DISCUSSION CHECK (EVENT_ID IS NULL) NOT VALID");
        try
        {
            assertThatThrownBy(() -> eventFacade.createEvent(login, groupId, eventInput(title)))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_test_no_event_discussion");
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM T_EVENT WHERE TITLE = ?", Integer.class, title)).isZero();
        }
        finally
        {
            jdbcTemplate.execute("ALTER TABLE T_DISCUSSION DROP CONSTRAINT CK_TEST_NO_EVENT_DISCUSSION");
        }
    }

    /**
     * A group created by the application gets one valid discussion and the database refuses a second one.
     */
    @Test
    void groupCreatedByTheApplicationHasOneDiscussion()
    {
        long createdGroupId =
                groupFacade.createGroup(authorLogin(), new CreateGroupInput("Volejbal", null, null)).id();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM T_DISCUSSION WHERE GROUP_ID = ? AND EVENT_ID IS NULL AND VALID = TRUE",
                Integer.class, createdGroupId)).isEqualTo(1);
        assertThatThrownBy(() -> data.groupDiscussion(createdGroupId, authorId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_t_discussion_group");
    }

    /**
     * A real constraint violation while the discussion is inserted rolls the group and its owner back as well.
     */
    @Test
    void failedDiscussionInsertRollsBackTheGroup()
    {
        String login = authorLogin();
        String name = "Rollback " + UUID.randomUUID();
        String membershipsOfAuthor = "SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE USER_ID = ?";
        Integer membershipsBefore = jdbcTemplate.queryForObject(membershipsOfAuthor, Integer.class, authorId);
        // NOT VALID skips the existing rows, so only new group discussions are refused.
        jdbcTemplate.execute("ALTER TABLE T_DISCUSSION "
                + "ADD CONSTRAINT CK_TEST_NO_GROUP_DISCUSSION CHECK (GROUP_ID IS NULL) NOT VALID");
        try
        {
            assertThatThrownBy(() -> groupFacade.createGroup(login, new CreateGroupInput(name, null, null)))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_test_no_group_discussion");
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM T_GROUP WHERE NAME = ?", Integer.class, name)).isZero();
            assertThat(jdbcTemplate.queryForObject(membershipsOfAuthor, Integer.class, authorId))
                    .isEqualTo(membershipsBefore);
        }
        finally
        {
            jdbcTemplate.execute("ALTER TABLE T_DISCUSSION DROP CONSTRAINT CK_TEST_NO_GROUP_DISCUSSION");
        }
    }

    /**
     * Stores comments from several threads released at the same moment and returns their identifiers.
     */
    private static List<Long> storeAtOnce(Callable<CommentView> contribution) throws Exception
    {
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<CommentView>> attempts = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(THREADS))
        {
            for (int i = 0; i < THREADS; i++)
            {
                attempts.add(executor.submit(() ->
                {
                    ready.countDown();
                    start.await();

                    return contribution.call();
                }));
            }
            ready.await();
            start.countDown();
        }

        List<Long> ids = new ArrayList<>();
        for (Future<CommentView> attempt : attempts)
        {
            ids.add(attempt.get().id());
        }

        return ids;
    }

    /**
     * Waits until some statement of this test database waits for a lock, or until the attempt ends without waiting.
     */
    private void awaitLockWaitOrEnd(Future<?> attempt)
    {
        while (!attempt.isDone() && Objects.requireNonNull(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_locks WHERE NOT granted", Integer.class)) == 0)
        {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
        }
    }

    private void invalidateWithoutWaiting(long commentId)
    {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
        {
            jdbcTemplate.execute("SET LOCAL lock_timeout = '300ms'");
            jdbcTemplate.update("UPDATE T_DISCUSSION_COMMENT SET VALID = FALSE WHERE ID = ?", commentId);
        });
    }

    private Map<String, Object> commentRow(long commentId)
    {
        return jdbcTemplate.queryForMap("SELECT * FROM T_DISCUSSION_COMMENT WHERE ID = ?", commentId);
    }

    private @Nullable Integer replyCount(long parentId)
    {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_DISCUSSION_COMMENT WHERE PARENT_ID = ?",
                Integer.class, parentId);
    }

    private String authorLogin()
    {
        return login(authorId);
    }

    private String login(long userId)
    {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                "SELECT LOGIN FROM T_USER WHERE ID = ?", String.class, userId));
    }

    private long registerMember(HttpTestSupport http, HttpClient client) throws Exception
    {
        String login = HttpTestSupport.uniqueLogin("member");
        http.registerAndLogin(client, login);
        long memberId = data.userId(login);
        data.addMembership(groupId, memberId, "MEMBER");

        return memberId;
    }

    private String discussionPath()
    {
        return "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion";
    }

    private @Nullable Long groupVersion()
    {
        return jdbcTemplate.queryForObject("SELECT VERSION FROM T_GROUP WHERE ID = ?", Long.class, groupId);
    }

    private static CreateEventInput eventInput(String title)
    {
        OffsetDateTime startsAt = OffsetDateTime.now(ZoneOffset.UTC).plusDays(7);

        return new CreateEventInput(title, null, "Ostrava", startsAt, startsAt.plusHours(2),
                startsAt.minusDays(1), null);
    }

    private void invalidateDiscussion(long discussionId)
    {
        jdbcTemplate.update("UPDATE T_DISCUSSION SET VALID = FALSE WHERE ID = ?", discussionId);
    }

    private CommentPage comments(String login, long threadId, @Nullable String cursor)
    {
        return discussionFacade.listComments(login, groupId, eventId, threadId, null, cursor, 2);
    }

    /**
     * Follows the cursors to the last page of one level of the comments of the group.
     */
    private List<Long> idsOfAllGroupPages(long threadId, @Nullable Long parentId)
    {
        String login = authorLogin();
        CommentPage page = discussionFacade.listGroupComments(login, groupId, threadId, parentId, null, 2);
        List<Long> ids = new ArrayList<>(ids(page));
        while (page.nextCursor() != null)
        {
            page = discussionFacade.listGroupComments(login, groupId, threadId, parentId, page.nextCursor(), 2);
            ids.addAll(ids(page));
        }

        return ids;
    }

    private static List<Long> ids(CommentPage page)
    {
        return page.content().stream().map(CommentView::id).toList();
    }

    private static JsonNode ok(HttpTestSupport http, HttpClient client, String path) throws Exception
    {
        HttpResponse<String> response = http.get(client, path);
        assertThat(response.statusCode()).isEqualTo(200);

        return http.json(response);
    }
}
