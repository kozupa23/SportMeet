package cz.osu.sportmeet;

import cz.osu.sportmeet.support.DiscussionTestData;
import cz.osu.sportmeet.support.HttpTestSupport;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTTP integration coverage for reading the comments of a discussion thread level by level (US-07-01).
 * Discussion data is inserted directly, because the tests need exact times, invalidated records and comments.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class EventDiscussionCommentsHttpTest
{
    private static final OffsetDateTime CREATED = OffsetDateTime.parse("2026-12-20T18:05:00+01:00");

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper mapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private HttpTestSupport http;
    private DiscussionTestData data;

    @BeforeEach
    void setUp()
    {
        http = new HttpTestSupport(port, mapper);
        data = new DiscussionTestData(jdbcTemplate);
    }

    @Test
    void readsTheTreeLevelByLevel() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long a = comment(f, null, "A", CREATED);
            long b = comment(f, null, "B", CREATED.plusMinutes(1));
            long a1 = comment(f, a, "A1", CREATED.plusMinutes(2));
            long a2 = comment(f, a, "A2", CREATED.plusMinutes(3));
            long a11 = comment(f, a1, "A11", CREATED.plusMinutes(4));

            JsonNode roots = ok(owner, f.path());
            assertThat(ids(roots)).containsExactly(b, a);
            assertThat(replyCounts(roots)).containsExactly(0L, 2L);
            JsonNode first = roots.get("content").get(0);
            assertThat(first.has("parentId")).isTrue();
            assertThat(first.get("parentId").isNull()).isTrue();
            assertThat(first.get("threadId").asLong()).isEqualTo(f.threadId());
            assertThat(first.get("content").asString()).isEqualTo("B");
            assertThat(first.get("author").get("id").asLong()).isEqualTo(f.ownerId());
            assertThat(first.get("author").get("displayName").asString()).isEqualTo("Sport Fan");
            assertThat(first.get("createdAt").asString()).isEqualTo("2026-12-20T17:06:00Z");

            JsonNode replies = ok(owner, f.path() + "?parentId=" + a);
            assertThat(ids(replies)).containsExactly(a2, a1);
            assertThat(replyCounts(replies)).containsExactly(0L, 1L);
            assertThat(replies.get("content").get(0).get("parentId").asLong()).isEqualTo(a);

            assertThat(ids(ok(owner, f.path() + "?parentId=" + a1))).containsExactly(a11);
            assertThat(ids(ok(owner, f.path() + "?parentId=" + b))).isEmpty();
        }
    }

    @Test
    void pagesAreStableForEqualTimestamps() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            List<Long> created = new ArrayList<>();
            for (int i = 0; i < 5; i++)
            {
                created.add(comment(f, null, "Same time", CREATED));
            }

            JsonNode first = ok(owner, f.path() + "?size=2");
            JsonNode second = ok(owner, f.path() + "?size=2&cursor=" + cursor(first));
            JsonNode third = ok(owner, f.path() + "?size=2&cursor=" + cursor(second));

            assertThat(ids(first)).containsExactly(created.get(4), created.get(3));
            assertThat(ids(second)).containsExactly(created.get(2), created.get(1));
            assertThat(ids(third)).containsExactly(created.get(0));
            assertThat(third.get("nextCursor").isNull()).isTrue();
        }
    }

    @Test
    void repliesArePagedToo() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long root = comment(f, null, "Root", CREATED);
            long first = comment(f, root, "First", CREATED.plusMinutes(1));
            long second = comment(f, root, "Second", CREATED.plusMinutes(2));
            long third = comment(f, root, "Third", CREATED.plusMinutes(3));
            String path = f.path() + "?size=2&parentId=" + root;

            JsonNode page = ok(owner, path);
            JsonNode next = ok(owner, path + "&cursor=" + cursor(page));

            assertThat(ids(page)).containsExactly(third, second);
            assertThat(ids(next)).containsExactly(first);
            assertThat(next.get("nextCursor").isNull()).isTrue();
        }
    }

    @Test
    void newCommentBetweenPagesCausesNoDuplicates() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long first = comment(f, null, "First", CREATED);
            long second = comment(f, null, "Second", CREATED.plusMinutes(1));
            long third = comment(f, null, "Third", CREATED.plusMinutes(2));
            JsonNode page = ok(owner, f.path() + "?size=2");
            assertThat(ids(page)).containsExactly(third, second);

            long newest = comment(f, null, "Newest", CREATED.plusMinutes(3));

            assertThat(ids(ok(owner, f.path() + "?size=2&cursor=" + cursor(page)))).containsExactly(first);
            assertThat(ids(ok(owner, f.path()))).containsExactly(newest, third, second, first);
        }
    }

    @Test
    void exactlyFullPageHasNoNextCursor() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            comment(f, null, "First", CREATED);
            comment(f, null, "Second", CREATED);

            JsonNode page = ok(owner, f.path() + "?size=2");

            assertThat(ids(page)).hasSize(2);
            assertThat(page.get("nextCursor").isNull()).isTrue();
        }
    }

    @Test
    void blankOptionalParametersMeanFirstPage() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long root = comment(f, null, "Root", CREATED);
            comment(f, root, "Reply", CREATED.plusMinutes(1));

            assertThat(ok(owner, f.path() + "?parentId=&cursor=")).isEqualTo(ok(owner, f.path()));
        }
    }

    @Test
    void cursorNeverOpensForeignContent() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long otherThread = data.thread(f.discussionId(), f.ownerId(), "Other", CREATED);
            long older = comment(f, null, "Older", CREATED);
            long newer = comment(f, null, "Newer", CREATED.plusMinutes(5));
            long reply = comment(f, older, "Reply", CREATED.plusMinutes(1));
            comment(f, older, "Later reply", CREATED.plusMinutes(2));
            data.comment(otherThread, null, f.ownerId(), "Foreign", CREATED.plusMinutes(3));
            data.comment(otherThread, null, f.ownerId(), "Foreign newer", CREATED.plusMinutes(4));
            String foreignCursor = cursor(ok(owner, f.path(otherThread) + "?size=1"));
            String replyCursor = cursor(ok(owner, f.path() + "?size=1&parentId=" + older));

            JsonNode fromForeignThread = ok(owner, f.path() + "?cursor=" + foreignCursor);
            assertThat(ids(fromForeignThread)).containsExactly(older);
            assertOwnLevel(fromForeignThread, f.threadId(), null);

            JsonNode fromReplyLevel = ok(owner, f.path() + "?cursor=" + replyCursor);
            assertThat(ids(fromReplyLevel)).containsExactly(older).doesNotContain(newer, reply);
            assertOwnLevel(fromReplyLevel, f.threadId(), null);

            JsonNode replies = ok(owner, f.path() + "?parentId=" + older + "&cursor=" + foreignCursor);
            assertThat(ids(replies)).hasSize(2);
            assertOwnLevel(replies, f.threadId(), older);
        }
    }

    @Test
    void authorsStayVisibleAfterLeavingOrBeingBlocked() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long authorId = data.user("Former Author");
            data.addMembership(f.groupId(), authorId, "MEMBER");
            data.comment(f.threadId(), null, authorId, "Bye", CREATED);
            data.endMembership(f.groupId(), authorId);
            jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE ID = ?", authorId);

            JsonNode body = ok(owner, f.path());

            assertThat(body.get("content").get(0).get("author").get("displayName").asString())
                    .isEqualTo("Former Author");
        }
    }

    @Test
    void emptyThreadReturnsEmptyPage() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);

            JsonNode body = ok(owner, f.path());

            assertThat(body.get("content")).isEmpty();
            assertThat(body.has("nextCursor")).isTrue();
            assertThat(body.get("nextCursor").isNull()).isTrue();
        }
    }

    @Test
    void foreignOrInvalidThreadIsNotFound() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long otherEventId = data.event(f.groupId(), f.ownerId(), "Match");
            long otherEventThread = data.thread(data.eventDiscussion(otherEventId, f.ownerId()), f.ownerId(),
                    "Other event", CREATED);
            long groupThread = data.thread(data.groupDiscussion(f.groupId(), f.ownerId()), f.ownerId(), "Group",
                    CREATED);
            long invalidThread = data.thread(f.discussionId(), f.ownerId(), "Invalid", CREATED);
            jdbcTemplate.update("UPDATE T_DISCUSSION_THREAD SET VALID = FALSE WHERE ID = ?", invalidThread);

            for (long threadId : new long[]{otherEventThread, groupThread, invalidThread, Long.MAX_VALUE})
            {
                assertProblem(http.get(owner, f.path(threadId)), 404, "Thread not found", "Thread not found.");
            }

            jdbcTemplate.update("UPDATE T_DISCUSSION SET VALID = FALSE WHERE ID = ?", f.discussionId());

            assertProblem(http.get(owner, f.path()), 404, "Thread not found", "Thread not found.");
        }
    }

    @Test
    void foreignOrInvalidParentIsNotFound() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long otherThread = data.thread(f.discussionId(), f.ownerId(), "Other", CREATED);
            long foreign = data.comment(otherThread, null, f.ownerId(), "Foreign", CREATED);
            long invalid = comment(f, null, "Invalid", CREATED);
            invalidate(invalid);

            for (long parentId : new long[]{foreign, invalid, Long.MAX_VALUE})
            {
                assertProblem(http.get(owner, f.path() + "?parentId=" + parentId), 404, "Comment not found",
                        "Comment not found.");
            }
        }
    }

    @Test
    void invalidCommentsAreHiddenWithTheirReplies() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long visible = comment(f, null, "Visible", CREATED);
            long hidden = comment(f, null, "Hidden", CREATED);
            comment(f, hidden, "Under hidden", CREATED.plusMinutes(1));
            long reply = comment(f, visible, "Reply", CREATED.plusMinutes(1));
            long hiddenReply = comment(f, visible, "Hidden reply", CREATED.plusMinutes(2));
            invalidate(hidden);
            invalidate(hiddenReply);

            JsonNode roots = ok(owner, f.path());

            assertThat(ids(roots)).containsExactly(visible);
            assertThat(replyCounts(roots)).containsExactly(1L);
            assertThat(ids(ok(owner, f.path() + "?parentId=" + visible))).containsExactly(reply);
        }
    }

    @Test
    void accessIsCheckedOnEveryPage() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient();
             HttpClient stranger = HttpTestSupport.newClient();
             HttpClient anonymous = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            comment(f, null, "First", CREATED);
            comment(f, null, "Second", CREATED.plusMinutes(1));
            long memberId = data.userId(register(member, "member"));
            data.addMembership(f.groupId(), memberId, "MEMBER");
            register(stranger, "stranger");
            String next = f.path() + "?size=1&cursor=" + cursor(ok(member, f.path() + "?size=1"));
            ok(member, next);

            data.endMembership(f.groupId(), memberId);

            assertProblem(http.get(member, next), 404, "Group not found", "Group not found.");
            assertThat(http.get(anonymous, f.path()).statusCode()).isEqualTo(401);

            long publicGroup = createGroup(owner, "PUBLIC");
            long publicEvent = data.event(publicGroup, f.ownerId(), "Public training");
            long publicThread = data.thread(data.eventDiscussion(publicEvent, f.ownerId()), f.ownerId(), "Public",
                    CREATED);
            assertProblem(http.get(stranger, path(publicGroup, publicEvent, publicThread)), 403,
                    "Operation not allowed", "You are not allowed to read this discussion.");
        }
    }

    @Test
    void contentIsReturnedVerbatim() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            String login = register(owner, "owner");
            Fixture f = fixture(owner, data.userId(login));
            String content = "<script>alert(1)</script> & \"ahoj\" 🏐";
            comment(f, null, content, CREATED);

            HttpResponse<String> response = http.get(owner, f.path());

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(http.json(response).get("content").get(0).get("content").asString()).isEqualTo(content);
            assertThat(response.body()).doesNotContain(login, "@example.com");
        }
    }

    @Test
    void malformedRequestsAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            String threads = "/api/v1/groups/" + f.groupId() + "/events/" + f.eventId() + "/discussion/threads/";

            assertBadRequest(http.get(owner, f.path() + "?cursor=%25%25"), "Cursor is invalid.");
            assertBadRequest(http.get(owner, threads + "abc/comments"), "Identifiers must be numbers.");
            assertBadRequest(http.get(owner, f.path() + "?parentId=abc"), "Identifiers must be numbers.");
            assertBadRequest(http.get(owner, f.path() + "?size=0"), "Page size must be between 1 and 100.");
            assertBadRequest(http.get(owner, f.path() + "?size=101"), "Page size must be between 1 and 100.");
        }
    }

    @Test
    void readingChangesNothing() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long root = comment(f, null, "Root", CREATED);
            comment(f, root, "Reply", CREATED.plusMinutes(1));
            List<Long> before = state(f.groupId());

            ok(owner, f.path());
            ok(owner, f.path() + "?parentId=" + root);

            assertThat(state(f.groupId())).isEqualTo(before);
        }
    }

    private Fixture fixture(HttpClient owner) throws Exception
    {
        return fixture(owner, data.userId(register(owner, "owner")));
    }

    /**
     * Creates a private group of the signed-in owner with an event, its discussion and one thread.
     */
    private Fixture fixture(HttpClient owner, long ownerId) throws Exception
    {
        long groupId = createGroup(owner, "PRIVATE");
        long eventId = data.event(groupId, ownerId, "Training");
        long discussionId = data.eventDiscussion(eventId, ownerId);
        long threadId = data.thread(discussionId, ownerId, "Thread", CREATED);

        return new Fixture(ownerId, groupId, eventId, discussionId, threadId);
    }

    private long comment(Fixture fixture, @Nullable Long parentId, String content, OffsetDateTime createdAt)
    {
        return data.comment(fixture.threadId(), parentId, fixture.ownerId(), content, createdAt);
    }

    private String register(HttpClient client, String prefix) throws Exception
    {
        String login = HttpTestSupport.uniqueLogin(prefix);
        http.registerAndLogin(client, login);

        return login;
    }

    private long createGroup(HttpClient owner, String visibility) throws Exception
    {
        HttpResponse<String> response = http.send(owner, "POST", "/api/v1/groups",
                "{\"name\":\"Florbal\",\"visibility\":\"" + visibility + "\"}", http.csrf(owner));
        assertThat(response.statusCode()).isEqualTo(201);

        return http.json(response).get("id").asLong();
    }

    private static String path(long groupId, long eventId, long threadId)
    {
        return "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion/threads/" + threadId + "/comments";
    }

    private void invalidate(long commentId)
    {
        jdbcTemplate.update("UPDATE T_DISCUSSION_COMMENT SET VALID = FALSE WHERE ID = ?", commentId);
    }

    private JsonNode ok(HttpClient client, String path) throws Exception
    {
        HttpResponse<String> response = http.get(client, path);
        assertThat(response.statusCode()).isEqualTo(200);

        return http.json(response);
    }

    private void assertProblem(HttpResponse<String> response, int status, String title, String detail)
    {
        assertThat(response.statusCode()).isEqualTo(status);
        JsonNode problem = http.json(response);
        assertThat(problem.get("title").asString()).isEqualTo(title);
        assertThat(problem.get("detail").asString()).isEqualTo(detail);
    }

    private void assertBadRequest(HttpResponse<String> response, String detail)
    {
        assertProblem(response, 400, "Invalid discussion request", detail);
    }

    private static void assertOwnLevel(JsonNode body, long threadId, @Nullable Long parentId)
    {
        assertThat(body.get("content").valueStream().toList()).allSatisfy(comment ->
        {
            assertThat(comment.get("threadId").asLong()).isEqualTo(threadId);
            if (parentId == null)
            {
                assertThat(comment.get("parentId").isNull()).isTrue();
            }
            else
            {
                assertThat(comment.get("parentId").asLong()).isEqualTo(parentId);
            }
        });
    }

    private static String cursor(JsonNode body)
    {
        assertThat(body.get("nextCursor").isNull()).isFalse();

        return body.get("nextCursor").asString();
    }

    private static List<Long> ids(JsonNode body)
    {
        return body.get("content").valueStream().map(comment -> comment.get("id").asLong()).toList();
    }

    private static List<Long> replyCounts(JsonNode body)
    {
        return body.get("content").valueStream().map(comment -> comment.get("replyCount").asLong()).toList();
    }

    private List<Long> state(long groupId)
    {
        return List.of(
                count("SELECT VERSION FROM T_GROUP WHERE ID = " + groupId),
                count("SELECT COUNT(*) FROM T_DISCUSSION"),
                count("SELECT COUNT(*) FROM T_DISCUSSION_THREAD"),
                count("SELECT COUNT(*) FROM T_DISCUSSION_COMMENT"));
    }

    private long count(String sql)
    {
        Long value = jdbcTemplate.queryForObject(sql, Long.class);

        return value == null ? 0 : value;
    }

    private record Fixture(long ownerId, long groupId, long eventId, long discussionId, long threadId)
    {
        String path()
        {
            return path(threadId);
        }

        String path(long thread)
        {
            return EventDiscussionCommentsHttpTest.path(groupId, eventId, thread);
        }
    }
}
