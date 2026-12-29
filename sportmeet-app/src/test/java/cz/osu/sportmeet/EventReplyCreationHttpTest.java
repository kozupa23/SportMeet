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
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTTP integration coverage for replying to a comment of an event discussion (US-07-04).
 * Every rejected request is checked to have written nothing.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class EventReplyCreationHttpTest
{
    private static final OffsetDateTime EARLIER = OffsetDateTime.parse("2026-12-20T17:05:00Z");
    private static final String INVALID_REQUEST = "Invalid discussion request";
    private static final String CONTRIBUTION_DENIED = "You are not allowed to contribute to this discussion.";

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
    void everyMemberRoleRepliesToACommentOfAnotherUser() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient deputy = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            String ownerLogin = register(owner, "owner");
            long ownerId = data.userId(ownerLogin);
            String deputyLogin = register(deputy, "deputy");
            long deputyId = data.userId(deputyLogin);
            String memberLogin = register(member, "member");
            long memberId = data.userId(memberLogin);
            // The comment is written by someone who is not among the callers.
            Target target = target(createGroup(owner, "PRIVATE"), data.user("Ota"));
            data.addMembership(target.groupId(), deputyId, "SECONDARY_OWNER");
            data.addMembership(target.groupId(), memberId, "MEMBER");
            Map<String, Object> parentBefore = row(target.commentId());

            for (Map.Entry<HttpClient, Long> caller : List.of(Map.entry(owner, ownerId),
                    Map.entry(deputy, deputyId), Map.entry(member, memberId)))
            {
                HttpResponse<String> response = reply(caller.getKey(), target, text("  U haly \n"));

                assertThat(response.statusCode()).isEqualTo(201);
                assertThat(response.headers().firstValue("Location")).isEmpty();
                assertThat(response.body()).doesNotContain(ownerLogin, deputyLogin, memberLogin, "@example.com");
                JsonNode reply = http.json(response);
                assertThat(reply.get("threadId").asLong()).isEqualTo(target.threadId());
                assertThat(reply.get("parentId").asLong()).isEqualTo(target.commentId());
                assertThat(reply.get("content").asString()).isEqualTo("U haly");
                assertThat(reply.get("author").get("id").asLong()).isEqualTo(caller.getValue());
                assertThat(reply.get("replyCount").asLong()).isZero();
                assertThat(row(reply.get("id").asLong()))
                        .containsEntry("THREAD_ID", target.threadId())
                        .containsEntry("PARENT_ID", target.commentId())
                        .containsEntry("AUTHOR_ID", caller.getValue())
                        .containsEntry("CREATED_BY_OBJECT_ID", caller.getValue())
                        .containsEntry("CONTENT", "U haly")
                        .containsEntry("VALID", true)
                        .containsEntry("EDITED_AT", null);
            }

            assertThat(row(target.commentId())).isEqualTo(parentBefore);
        }
    }

    /**
     * Comment A has replies B and E, and B has a reply C: every one is listed only under its direct parent.
     */
    @Test
    void repliesAreListedUnderTheirDirectParentAtAnyDepth() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Target a = target(createGroup(owner, "PRIVATE"), ownerId);

            JsonNode b = created(reply(owner, a, text("B")));
            JsonNode e = created(reply(owner, a, text("E")));
            JsonNode c = created(reply(owner, a.withComment(b.get("id").asLong()), text("C")));

            JsonNode roots = listed(owner, a, null);
            assertThat(roots.size()).isEqualTo(1);
            assertThat(roots.get(0).get("id").asLong()).isEqualTo(a.commentId());
            assertThat(roots.get(0).get("replyCount").asLong()).isEqualTo(2);
            JsonNode replies = listed(owner, a, a.commentId());
            assertThat(replies.size()).isEqualTo(2);
            assertThat(replies.get(0)).isEqualTo(e);
            assertThat(replies.get(1).get("id")).isEqualTo(b.get("id"));
            assertThat(replies.get(1).get("replyCount").asLong()).isEqualTo(1);
            JsonNode nested = listed(owner, a, b.get("id").asLong());
            assertThat(nested.size()).isEqualTo(1);
            assertThat(nested.get(0)).isEqualTo(c);
            assertThat(c.get("parentId")).isEqualTo(b.get("id"));
        }
    }

    /**
     * No depth limit has been agreed (OD-07-07), so none may be hidden in the code.
     */
    @Test
    void depthOfRepliesIsNotLimited() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Target target = target(createGroup(owner, "PRIVATE"), ownerId);

            for (int depth = 1; depth <= 15; depth++)
            {
                JsonNode reply = created(reply(owner, target, text("Level " + depth)));

                assertThat(reply.get("parentId").asLong()).isEqualTo(target.commentId());
                target = target.withComment(reply.get("id").asLong());
            }
        }
    }

    @Test
    void sameTextsCreateSeparateReplies() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Target target = target(createGroup(owner, "PRIVATE"), ownerId);

            long first = created(reply(owner, target, text("Ano"))).get("id").asLong();
            long second = created(reply(owner, target, text("Ano"))).get("id").asLong();

            assertThat(listed(owner, target, target.commentId()).valueStream()
                    .map(reply -> reply.get("id").asLong())).containsExactly(second, first);
        }
    }

    @Test
    void textFollowsTheRulesOfAComment() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Target target = target(createGroup(owner, "PRIVATE"), ownerId);
            Map<String, String> detailByBody = Map.of(
                    "{}", "Comment content is required.",
                    "{\"content\":null}", "Comment content is required.",
                    text(""), "Comment content must not be blank.",
                    text(" \n\t "), "Comment content must not be blank.",
                    text("a\u0000b"), "Comment content must not contain control characters.",
                    text("a".repeat(2001)), "Comment content is too long.");
            long before = comments();

            for (Map.Entry<String, String> invalid : detailByBody.entrySet())
            {
                assertProblem(reply(owner, target, invalid.getKey()), 400, INVALID_REQUEST, invalid.getValue());
            }

            assertThat(comments()).isEqualTo(before);
            for (String valid : List.of("a", "x".repeat(2000), "První\n\t<b>druhý</b> 🏐"))
            {
                assertThat(created(reply(owner, target, text(valid))).get("content").asString()).isEqualTo(valid);
            }
        }
    }

    /**
     * The parent is given only by the URL, so even the right {@code parentId} in the body is refused.
     */
    @Test
    void malformedBodiesAndForgedPropertiesAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Target target = target(createGroup(owner, "PRIVATE"), ownerId);
            // The first entry is a request without any body.
            List<String> bodies = Arrays.asList(null, "null", "[]", "{\"content\":", "{\"content\":{}}",
                    "{\"content\":\"Sraz\",\"parentId\":" + target.commentId() + "}",
                    "{\"content\":\"Sraz\",\"parentId\":null}",
                    "{\"content\":\"Sraz\",\"id\":1}",
                    "{\"content\":\"Sraz\",\"threadId\":" + target.threadId() + "}",
                    "{\"content\":\"Sraz\",\"authorId\":1}",
                    "{\"content\":\"Sraz\",\"createdAt\":\"2026-12-20T17:05:00Z\"}",
                    "{\"content\":\"Sraz\",\"editedAt\":null}",
                    "{\"content\":\"Sraz\",\"valid\":false}");
            long before = comments();

            for (String body : bodies)
            {
                assertProblem(reply(owner, target, body), 400, INVALID_REQUEST, "Request body is invalid.");
            }
            String path = target.commentsPath() + "/abc/replies";
            assertProblem(http.send(owner, "POST", path, text("Sraz"), http.csrf(owner)), 400, INVALID_REQUEST,
                    "Identifiers must be numbers.");

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * The caller may contribute to all of these places, so only the position of the parent decides.
     */
    @Test
    void parentMustBeAValidCommentOfTheThread() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            Target target = target(groupId, ownerId);
            long otherThread = data.thread(target.discussionId(), ownerId, "Vybavení", EARLIER);
            long groupThread = data.thread(data.groupDiscussion(groupId, ownerId), ownerId, "Group", EARLIER);
            long invalid = data.comment(target.threadId(), null, ownerId, "Invalid", EARLIER);
            jdbcTemplate.update("UPDATE T_DISCUSSION_COMMENT SET VALID = FALSE WHERE ID = ?", invalid);
            long before = comments();

            for (long parentId : List.of(
                    data.comment(otherThread, null, ownerId, "Other thread", EARLIER),
                    data.comment(groupThread, null, ownerId, "Group discussion", EARLIER),
                    target(groupId, ownerId).commentId(),
                    target(createGroup(owner, "PRIVATE"), ownerId).commentId(),
                    invalid, Long.MAX_VALUE, 0L, -1L))
            {
                assertProblem(reply(owner, target.withComment(parentId), text("U haly")), 404, "Comment not found",
                        "Comment not found.");
            }

            // The four foreign parents were inserted by the test itself.
            assertThat(comments()).isEqualTo(before + 4);
            assertThat(repliesIn(target.threadId())).isZero();
        }
    }

    @Test
    void threadMustBelongToTheDiscussionOfTheEvent() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            Target target = target(groupId, ownerId);
            Target otherEvent = target(groupId, ownerId);
            Target invalidThread = target(groupId, ownerId);
            jdbcTemplate.update("UPDATE T_DISCUSSION_THREAD SET VALID = FALSE WHERE ID = ?",
                    invalidThread.threadId());
            Target invalidDiscussion = target(groupId, ownerId);
            jdbcTemplate.update("UPDATE T_DISCUSSION SET VALID = FALSE WHERE ID = ?",
                    invalidDiscussion.discussionId());
            long before = comments();

            // The thread and its comment exist and match each other, only the event in the URL is a different one.
            for (Target place : List.of(otherEvent.atEvent(target.groupId(), target.eventId()), invalidThread,
                    invalidDiscussion))
            {
                assertProblem(reply(owner, place, text("U haly")), 404, "Thread not found", "Thread not found.");
            }

            assertThat(comments()).isEqualTo(before);
        }
    }

    @Test
    void authenticationAndCsrfAreRequired() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient anonymous = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Target target = target(createGroup(owner, "PUBLIC"), ownerId);
            long before = comments();

            assertThat(reply(anonymous, target, text("U haly")).statusCode()).isEqualTo(401);
            assertThat(http.send(owner, "POST", target.repliesPath(), text("U haly"), null).statusCode())
                    .isEqualTo(403);

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * The answer does not depend on whether the event, thread and parent exist or on the submitted text.
     */
    @Test
    void nonMembersLearnNothingAboutTheDiscussion() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient stranger = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            register(stranger, "stranger");
            Target publicTarget = target(createGroup(owner, "PUBLIC"), ownerId);
            Target privateTarget = target(createGroup(owner, "PRIVATE"), ownerId);
            long before = comments();

            for (String body : List.of(text("U haly"), "{}"))
            {
                for (Target place : withMissingParts(publicTarget))
                {
                    assertProblem(reply(stranger, place, body), 403, "Operation not allowed", CONTRIBUTION_DENIED);
                }
                for (Target place : withMissingParts(privateTarget))
                {
                    assertProblem(reply(stranger, place, body), 404, "Group not found", "Group not found.");
                }
            }

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * Everything changes between two requests of the same session, as if a reply form had been left open.
     */
    @Test
    void permissionsAndValidityAreCheckedAgainForEveryReply() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long memberId = data.userId(register(member, "member"));
            Target target = target(createGroup(owner, "PRIVATE"), ownerId);
            data.addMembership(target.groupId(), memberId, "MEMBER");
            Target ownReply = target.withComment(
                    created(reply(member, target, text("U haly"))).get("id").asLong());

            data.endMembership(target.groupId(), memberId);
            assertProblem(reply(member, target, text("Ještě já")), 404, "Group not found", "Group not found.");

            jdbcTemplate.update("UPDATE T_DISCUSSION_COMMENT SET VALID = FALSE WHERE ID = ?", target.commentId());
            assertProblem(reply(owner, target, text("Kde?")), 404, "Comment not found", "Comment not found.");
            // The earlier reply stays where it was, and only the direct parent must be valid (OD-07-16 is open).
            assertThat(row(ownReply.commentId())).containsEntry("PARENT_ID", target.commentId())
                    .containsEntry("VALID", true).containsEntry("AUTHOR_ID", memberId);
            created(reply(owner, ownReply, text("Kde?")));

            jdbcTemplate.update("UPDATE T_EVENT SET VALID = FALSE WHERE ID = ?", target.eventId());
            assertProblem(reply(owner, ownReply, text("Kde?")), 404, "Event not found", "Event not found.");

            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", target.groupId());
            assertProblem(reply(owner, ownReply, text("Kde?")), 404, "Group not found", "Group not found.");

            jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE ID = ?", ownerId);
            HttpResponse<String> blocked = reply(owner, ownReply, text("Kde?"));
            assertThat(blocked.statusCode()).isEqualTo(403);
            assertThat(http.json(blocked).get("title").asString()).isEqualTo("User account not active");

            assertThat(repliesIn(target.threadId())).isEqualTo(2);
        }
    }

    @Test
    void cancelledAndCompletedEventsAcceptReplies() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");

            for (String status : List.of("CANCELLED", "COMPLETED"))
            {
                Target target = target(groupId, ownerId);
                jdbcTemplate.update("UPDATE T_EVENT SET STATUS = ? WHERE ID = ?", status, target.eventId());

                created(reply(owner, target, text("U haly")));

                assertThat(jdbcTemplate.queryForObject("SELECT STATUS FROM T_EVENT WHERE ID = ?", String.class,
                        target.eventId())).isEqualTo(status);
            }
        }
    }

    private String register(HttpClient client, String prefix) throws Exception
    {
        String login = HttpTestSupport.uniqueLogin(prefix);
        http.registerAndLogin(client, login);

        return login;
    }

    private long createGroup(HttpClient owner, String visibility) throws Exception
    {
        return created(http.send(owner, "POST", "/api/v1/groups",
                "{\"name\":\"Florbal\",\"visibility\":\"" + visibility + "\"}", http.csrf(owner))).get("id").asLong();
    }

    /**
     * Inserts an event of the group with a discussion, one thread and one top-level comment in it.
     */
    private Target target(long groupId, long authorId)
    {
        long eventId = data.event(groupId, authorId, "Training");
        long discussionId = data.eventDiscussion(eventId, authorId);
        long threadId = data.thread(discussionId, authorId, "Doprava", EARLIER);

        return new Target(groupId, eventId, discussionId, threadId,
                data.comment(threadId, null, authorId, "Kde je sraz?", EARLIER));
    }

    /**
     * Returns the target itself and its copies with a parent, thread or event that does not exist.
     */
    private static List<Target> withMissingParts(Target target)
    {
        return List.of(target, target.withComment(Long.MAX_VALUE), target.inThread(Long.MAX_VALUE),
                target.atEvent(target.groupId(), Long.MAX_VALUE));
    }

    private String text(String content)
    {
        return mapper.writeValueAsString(Collections.singletonMap("content", content));
    }

    private HttpResponse<String> reply(HttpClient client, Target target, @Nullable String body) throws Exception
    {
        return http.send(client, "POST", target.repliesPath(), body, http.csrf(client));
    }

    private JsonNode created(HttpResponse<String> response)
    {
        assertThat(response.statusCode()).isEqualTo(201);

        return http.json(response);
    }

    private JsonNode listed(HttpClient client, Target target, @Nullable Long parentId) throws Exception
    {
        HttpResponse<String> response = http.get(client,
                target.commentsPath() + (parentId == null ? "" : "?parentId=" + parentId));
        assertThat(response.statusCode()).isEqualTo(200);

        return http.json(response).get("content");
    }

    private void assertProblem(HttpResponse<String> response, int status, String title, String detail)
    {
        assertThat(response.statusCode()).isEqualTo(status);
        JsonNode problem = http.json(response);
        assertThat(problem.get("title").asString()).isEqualTo(title);
        assertThat(problem.get("detail").asString()).isEqualTo(detail);
    }

    private Map<String, Object> row(long commentId)
    {
        return jdbcTemplate.queryForMap("SELECT * FROM T_DISCUSSION_COMMENT WHERE ID = ?", commentId);
    }

    private long comments()
    {
        return count("SELECT COUNT(*) FROM T_DISCUSSION_COMMENT");
    }

    private long repliesIn(long threadId)
    {
        return count("SELECT COUNT(*) FROM T_DISCUSSION_COMMENT WHERE PARENT_ID IS NOT NULL AND THREAD_ID = ?",
                threadId);
    }

    private long count(String sql, Object... values)
    {
        Long count = jdbcTemplate.queryForObject(sql, Long.class, values);

        return count == null ? 0 : count;
    }

    /**
     * Identifiers in the URL of a comment being replied to; the copies replace some of them to point elsewhere.
     */
    private record Target(long groupId, long eventId, long discussionId, long threadId, long commentId)
    {
        private Target atEvent(long otherGroupId, long otherEventId)
        {
            return new Target(otherGroupId, otherEventId, discussionId, threadId, commentId);
        }

        private Target inThread(long otherThreadId)
        {
            return new Target(groupId, eventId, discussionId, otherThreadId, commentId);
        }

        private Target withComment(long otherCommentId)
        {
            return new Target(groupId, eventId, discussionId, threadId, otherCommentId);
        }

        private String commentsPath()
        {
            return "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion/threads/" + threadId
                    + "/comments";
        }

        private String repliesPath()
        {
            return commentsPath() + "/" + commentId + "/replies";
        }
    }
}
