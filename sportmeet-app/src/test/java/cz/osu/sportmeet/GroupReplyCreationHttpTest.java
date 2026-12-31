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
 * HTTP integration coverage for replying to a comment in a thread of a group discussion (US-07-08).
 * Every rejected request is checked to have written nothing, above all no top-level comment instead of the reply.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GroupReplyCreationHttpTest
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
    void everyMemberRoleRepliesInPublicAndPrivateGroup() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient deputy = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long deputyId = data.userId(register(deputy, "deputy"));
            long memberId = data.userId(register(member, "member"));

            for (String visibility : List.of("PUBLIC", "PRIVATE"))
            {
                // The comment is written by someone who is not among the callers.
                Target target = target(createGroup(owner, visibility), data.user("Ota"));
                data.addMembership(target.groupId(), deputyId, "SECONDARY_OWNER");
                data.addMembership(target.groupId(), memberId, "MEMBER");
                Map<String, Object> parentBefore = row(target.commentId());

                for (Map.Entry<HttpClient, Long> caller : List.of(Map.entry(owner, ownerId),
                        Map.entry(deputy, deputyId), Map.entry(member, memberId)))
                {
                    HttpResponse<String> response = reply(caller.getKey(), target, text("  Já \n"));

                    assertThat(response.headers().firstValue("Location")).isEmpty();
                    JsonNode reply = created(response);
                    assertThat(reply.get("threadId").asLong()).isEqualTo(target.threadId());
                    assertThat(reply.get("parentId").asLong()).isEqualTo(target.commentId());
                    assertThat(reply.get("content").asString()).isEqualTo("Já");
                    assertThat(reply.get("author").get("id").asLong()).isEqualTo(caller.getValue());
                    assertThat(reply.get("replyCount").asLong()).isZero();
                    assertThat(row(reply.get("id").asLong()))
                            .containsEntry("THREAD_ID", target.threadId())
                            .containsEntry("PARENT_ID", target.commentId())
                            .containsEntry("AUTHOR_ID", caller.getValue())
                            .containsEntry("CREATED_BY_OBJECT_ID", caller.getValue())
                            .containsEntry("CONTENT", "Já")
                            .containsEntry("VALID", true)
                            .containsEntry("EDITED_AT", null);
                }

                assertThat(row(target.commentId())).isEqualTo(parentBefore);
            }
        }
    }

    /**
     * Comment A has replies B and E, and B has a reply C: every one is listed only under its direct parent.
     */
    @Test
    void repliesAreListedUnderTheirDirectParent() throws Exception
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
    void malformedRequestsAndForgedPropertiesAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Target target = target(createGroup(owner, "PRIVATE"), ownerId);
            // The first entry is a request without any body.
            List<String> bodies = Arrays.asList(null, "null", "[]", "{\"content\":", "{\"content\":{}}",
                    "{\"content\":\"Sraz\",\"parentId\":" + target.commentId() + "}",
                    "{\"content\":\"Sraz\",\"parentId\":null}",
                    "{\"content\":\"Sraz\",\"threadId\":" + target.threadId() + "}",
                    "{\"content\":\"Sraz\",\"authorId\":1,\"createdAt\":\"2026-12-20T17:05:00Z\",\"valid\":false,"
                            + "\"editedAt\":null}");
            long before = comments();

            for (String body : bodies)
            {
                assertProblem(reply(owner, target, body), 400, INVALID_REQUEST, "Request body is invalid.");
            }
            assertProblem(http.send(owner, "POST", target.commentsPath() + "/abc/replies", text("Sraz"),
                    http.csrf(owner)), 400, INVALID_REQUEST, "Identifiers must be numbers.");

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
            long eventThread = data.thread(data.eventDiscussion(data.event(groupId, ownerId, "Training"), ownerId),
                    ownerId, "Doprava", EARLIER);
            long commentOfAnEvent = data.comment(eventThread, null, ownerId, "Event", EARLIER);
            long commentOfOtherThread = target(groupId, ownerId).commentId();
            long commentOfOtherGroup = target(createGroup(owner, "PRIVATE"), ownerId).commentId();
            long invalid = data.comment(target.threadId(), null, ownerId, "Invalid", EARLIER);
            jdbcTemplate.update("UPDATE T_DISCUSSION_COMMENT SET VALID = FALSE WHERE ID = ?", invalid);
            long before = comments();

            for (long parentId : List.of(commentOfAnEvent, commentOfOtherThread, commentOfOtherGroup, invalid,
                    Long.MAX_VALUE, 0L, -1L))
            {
                assertProblem(reply(owner, target.withComment(parentId), text("Já")), 404, "Comment not found",
                        "Comment not found.");
            }

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * The thread and its comment exist and match each other, only the group in the URL is a different one or the
     * place is not valid any more.
     */
    @Test
    void threadMustBelongToTheDiscussionOfTheGroup() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            Target otherGroup = target(createGroup(owner, "PRIVATE"), ownerId);
            long eventThread = data.thread(data.eventDiscussion(data.event(groupId, ownerId, "Training"), ownerId),
                    ownerId, "Doprava", EARLIER);
            long eventComment = data.comment(eventThread, null, ownerId, "Event", EARLIER);
            Target invalidThread = target(groupId, ownerId);
            jdbcTemplate.update("UPDATE T_DISCUSSION_THREAD SET VALID = FALSE WHERE ID = ?",
                    invalidThread.threadId());
            Target invalidDiscussion = target(createGroup(owner, "PRIVATE"), ownerId);
            jdbcTemplate.update("UPDATE T_DISCUSSION SET VALID = FALSE WHERE GROUP_ID = ?",
                    invalidDiscussion.groupId());
            long before = comments();

            for (Target place : List.of(new Target(groupId, otherGroup.threadId(), otherGroup.commentId()),
                    new Target(groupId, eventThread, eventComment), invalidThread, invalidDiscussion))
            {
                assertProblem(reply(owner, place, text("Já")), 404, "Thread not found", "Thread not found.");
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

            assertThat(reply(anonymous, target, text("Já")).statusCode()).isEqualTo(401);
            assertThat(http.send(owner, "POST", target.repliesPath(), text("Já"), null).statusCode())
                    .isEqualTo(403);

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * The answer does not depend on whether the thread and the parent exist or on the submitted text.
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

            for (String body : List.of(text("Já"), "{}"))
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
            Target ownReply = target.withComment(created(reply(member, target, text("Já"))).get("id").asLong());

            data.endMembership(target.groupId(), memberId);
            assertProblem(reply(member, target, text("Ještě já")), 404, "Group not found", "Group not found.");

            jdbcTemplate.update("UPDATE T_DISCUSSION_COMMENT SET VALID = FALSE WHERE ID = ?", target.commentId());
            assertProblem(reply(owner, target, text("Kdy?")), 404, "Comment not found", "Comment not found.");
            // The earlier reply stays where it was, and only the direct parent must be valid (OD-07-16 is open).
            assertThat(row(ownReply.commentId())).containsEntry("PARENT_ID", target.commentId())
                    .containsEntry("VALID", true).containsEntry("AUTHOR_ID", memberId);
            created(reply(owner, ownReply, text("Kdy?")));

            jdbcTemplate.update("UPDATE T_DISCUSSION_THREAD SET VALID = FALSE WHERE ID = ?", target.threadId());
            assertProblem(reply(owner, ownReply, text("Kdy?")), 404, "Thread not found", "Thread not found.");

            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", target.groupId());
            assertProblem(reply(owner, ownReply, text("Kdy?")), 404, "Group not found", "Group not found.");

            jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE ID = ?", ownerId);
            HttpResponse<String> blocked = reply(owner, ownReply, text("Kdy?"));
            assertThat(blocked.statusCode()).isEqualTo(403);
            assertThat(http.json(blocked).get("title").asString()).isEqualTo("User account not active");

            // The first comment, the reply of the member and the one reply of the owner that was accepted.
            assertThat(count("SELECT COUNT(*) FROM T_DISCUSSION_COMMENT WHERE THREAD_ID = " + target.threadId()))
                    .isEqualTo(3);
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
     * Inserts a thread with one top-level comment into the discussion the group got when it was founded.
     */
    private Target target(long groupId, long authorId)
    {
        long threadId = data.thread(data.discussionOfGroup(groupId), authorId, "Vybavení", EARLIER);

        return new Target(groupId, threadId, data.comment(threadId, null, authorId, "Kdo vezme míče?", EARLIER));
    }

    /**
     * Returns the target itself and its copies with a parent or thread that does not exist.
     */
    private static List<Target> withMissingParts(Target target)
    {
        return List.of(target, target.withComment(Long.MAX_VALUE),
                new Target(target.groupId(), Long.MAX_VALUE, target.commentId()));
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

    private long count(String sql)
    {
        Long count = jdbcTemplate.queryForObject(sql, Long.class);

        return count == null ? 0 : count;
    }

    /**
     * Identifiers in the URL of a comment being replied to; the copy replaces the comment to point elsewhere.
     */
    private record Target(long groupId, long threadId, long commentId)
    {
        private Target withComment(long otherCommentId)
        {
            return new Target(groupId, threadId, otherCommentId);
        }

        private String commentsPath()
        {
            return "/api/v1/groups/" + groupId + "/discussion/threads/" + threadId + "/comments";
        }

        private String repliesPath()
        {
            return commentsPath() + "/" + commentId + "/replies";
        }
    }
}
