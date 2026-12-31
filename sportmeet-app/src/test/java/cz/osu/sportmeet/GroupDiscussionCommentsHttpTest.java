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
 * HTTP integration coverage for reading the comments of a thread of a group level by level (US-07-06).
 * Comments are inserted directly, because the application cannot add them to a group yet (US-07-08).
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GroupDiscussionCommentsHttpTest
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
            assertThat(first.propertyNames()).containsExactlyInAnyOrder("id", "threadId", "parentId", "content",
                    "author", "createdAt", "replyCount");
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

            JsonNode nested = ok(owner, f.path() + "?parentId=" + a1);
            assertThat(ids(nested)).containsExactly(a11);
            assertThat(nested.get("content").get(0).get("parentId").asLong()).isEqualTo(a1);
        }
    }

    @Test
    void commentsAndRepliesArePagedWithoutGapsForEqualTimestamps() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            List<Long> newestFirst = new ArrayList<>();
            for (int i = 0; i < 5; i++)
            {
                newestFirst.addFirst(comment(f, null, "Same time", CREATED));
            }
            long parent = newestFirst.getLast();
            List<Long> repliesNewestFirst = new ArrayList<>();
            for (int i = 0; i < 3; i++)
            {
                repliesNewestFirst.addFirst(comment(f, parent, "Same time", CREATED));
            }

            assertThat(pagedIds(owner, f.path() + "?size=2")).containsExactlyElementsOf(newestFirst);
            assertThat(pagedIds(owner, f.path() + "?size=2&parentId=" + parent))
                    .containsExactlyElementsOf(repliesNewestFirst);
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

    /**
     * A cursor is only a position in time: one from the discussion of an event moves the reading, but the comments
     * still come from the requested thread.
     */
    @Test
    void cursorOfAnotherThreadOpensNoForeignContent() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long eventId = data.event(f.groupId(), f.ownerId(), "Training");
            long eventThread = data.thread(data.eventDiscussion(eventId, f.ownerId()), f.ownerId(), "Event", CREATED);
            data.comment(eventThread, null, f.ownerId(), "Foreign", CREATED.plusMinutes(1));
            data.comment(eventThread, null, f.ownerId(), "Foreign newer", CREATED.plusMinutes(2));
            long older = comment(f, null, "Older", CREATED);
            comment(f, null, "Newer", CREATED.plusMinutes(5));
            String foreign = cursor(ok(owner, eventPath(f.groupId(), eventId, eventThread) + "?size=1"));

            assertThat(ids(ok(owner, f.path() + "?cursor=" + foreign))).containsExactly(older);
        }
    }

    /**
     * The caller may read both groups and the event, so every 404 comes from the thread not belonging to the
     * discussion in the address, not from a missing right.
     */
    @Test
    void foreignOrInvalidThreadIsNotFound() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long eventId = data.event(f.groupId(), f.ownerId(), "Training");
            long eventThread = data.thread(data.eventDiscussion(eventId, f.ownerId()), f.ownerId(), "Event", CREATED);
            long otherGroupThread = data.thread(data.discussionOfGroup(createGroup(owner, "PRIVATE")), f.ownerId(),
                    "Other group", CREATED);
            long invalidThread = data.thread(f.discussionId(), f.ownerId(), "Invalid", CREATED);
            jdbcTemplate.update("UPDATE T_DISCUSSION_THREAD SET VALID = FALSE WHERE ID = ?", invalidThread);
            ok(owner, f.path());
            ok(owner, eventPath(f.groupId(), eventId, eventThread));

            for (long threadId : new long[]{eventThread, otherGroupThread, invalidThread, Long.MAX_VALUE})
            {
                assertProblem(http.get(owner, path(f.groupId(), threadId)), 404, "Thread not found",
                        "Thread not found.");
            }
            assertProblem(http.get(owner, eventPath(f.groupId(), eventId, f.threadId())), 404, "Thread not found",
                    "Thread not found.");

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

    /**
     * The member has already read the first page when the membership ends or the group is invalidated.
     */
    @Test
    void accessIsCheckedOnEveryPage() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            comment(f, null, "First", CREATED);
            comment(f, null, "Second", CREATED.plusMinutes(1));
            long memberId = data.userId(register(member, "member"));
            data.addMembership(f.groupId(), memberId, "MEMBER");
            String next = f.path() + "?size=1&cursor=" + cursor(ok(member, f.path() + "?size=1"));
            ok(member, next);

            data.endMembership(f.groupId(), memberId);

            assertProblem(http.get(member, next), 404, "Group not found", "Group not found.");
            ok(owner, next);

            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", f.groupId());

            assertProblem(http.get(owner, next), 404, "Group not found", "Group not found.");
        }
    }

    /**
     * The answer is the same for an existing and an unknown thread, so it does not reveal which threads exist.
     */
    @Test
    void nonMembersLearnNothingAboutThreads() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient stranger = HttpTestSupport.newClient();
             HttpClient anonymous = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            long publicGroup = createGroup(owner, "PUBLIC");
            long publicThread = data.thread(data.discussionOfGroup(publicGroup), f.ownerId(), "Public", CREATED);
            register(stranger, "stranger");

            for (long threadId : new long[]{f.threadId(), Long.MAX_VALUE})
            {
                assertProblem(http.get(stranger, path(f.groupId(), threadId)), 404, "Group not found",
                        "Group not found.");
            }
            for (long threadId : new long[]{publicThread, Long.MAX_VALUE})
            {
                assertProblem(http.get(stranger, path(publicGroup, threadId)), 403, "Operation not allowed",
                        "You are not allowed to read this discussion.");
            }
            assertThat(http.get(anonymous, path(publicGroup, publicThread)).statusCode()).isEqualTo(401);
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
    void contentAndAuthorAreKeptAfterTheAuthorLeaves() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            String login = register(owner, "owner");
            Fixture f = fixture(owner, data.userId(login));
            long authorId = data.user("Former Author");
            data.addMembership(f.groupId(), authorId, "MEMBER");
            String content = "<script>alert(1)</script> & \"ahoj\" 🏐";
            data.comment(f.threadId(), null, authorId, content, CREATED);
            data.endMembership(f.groupId(), authorId);

            HttpResponse<String> response = http.get(owner, f.path());

            assertThat(response.statusCode()).isEqualTo(200);
            JsonNode comment = http.json(response).get("content").get(0);
            assertThat(comment.get("content").asString()).isEqualTo(content);
            assertThat(comment.get("author").get("displayName").asString()).isEqualTo("Former Author");
            assertThat(response.body()).doesNotContain(login, "@example.com");
        }
    }

    @Test
    void malformedRequestsAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            Fixture f = fixture(owner);
            String threads = "/api/v1/groups/" + f.groupId() + "/discussion/threads/";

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
     * Creates a private group of the signed-in owner with one thread in its discussion.
     */
    private Fixture fixture(HttpClient owner, long ownerId) throws Exception
    {
        long groupId = createGroup(owner, "PRIVATE");
        long discussionId = data.discussionOfGroup(groupId);

        return new Fixture(ownerId, groupId, discussionId, data.thread(discussionId, ownerId, "Thread", CREATED));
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

    private static String path(long groupId, long threadId)
    {
        return "/api/v1/groups/" + groupId + "/discussion/threads/" + threadId + "/comments";
    }

    private static String eventPath(long groupId, long eventId, long threadId)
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

    /**
     * Follows the cursors to the last page and returns the identifiers in the order they came.
     */
    private List<Long> pagedIds(HttpClient client, String path) throws Exception
    {
        JsonNode page = ok(client, path);
        List<Long> ids = new ArrayList<>(ids(page));
        while (!page.get("nextCursor").isNull())
        {
            page = ok(client, path + "&cursor=" + cursor(page));
            ids.addAll(ids(page));
        }

        return ids;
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
                count("SELECT SUM(VERSION) FROM T_DISCUSSION_THREAD"),
                count("SELECT COUNT(*) FROM T_DISCUSSION_COMMENT"),
                count("SELECT SUM(VERSION) FROM T_DISCUSSION_COMMENT"));
    }

    private long count(String sql)
    {
        Long value = jdbcTemplate.queryForObject(sql, Long.class);

        return value == null ? 0 : value;
    }

    private record Fixture(long ownerId, long groupId, long discussionId, long threadId)
    {
        String path()
        {
            return GroupDiscussionCommentsHttpTest.path(groupId, threadId);
        }
    }
}
