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
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTTP integration coverage for adding a top-level comment to a thread of a group discussion (US-07-08).
 * Every rejected request is checked to have written nothing.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GroupCommentCreationHttpTest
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
    void everyMemberRoleCommentsInPublicAndPrivateGroup() throws Exception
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

            for (String visibility : List.of("PUBLIC", "PRIVATE"))
            {
                Place place = place(createGroup(owner, visibility), ownerId);
                data.addMembership(place.groupId(), deputyId, "SECONDARY_OWNER");
                data.addMembership(place.groupId(), memberId, "MEMBER");

                for (Map.Entry<HttpClient, Long> caller : List.of(Map.entry(owner, ownerId),
                        Map.entry(deputy, deputyId), Map.entry(member, memberId)))
                {
                    HttpResponse<String> response = create(caller.getKey(), place, text("Kdo vezme míče?"));

                    assertThat(response.statusCode()).isEqualTo(201);
                    assertThat(response.headers().firstValue("Location")).isEmpty();
                    JsonNode comment = http.json(response);
                    assertThat(comment.get("threadId").asLong()).isEqualTo(place.threadId());
                    assertThat(comment.get("parentId").isNull()).isTrue();
                    assertThat(comment.get("content").asString()).isEqualTo("Kdo vezme míče?");
                    assertThat(comment.get("author").get("id").asLong()).isEqualTo(caller.getValue());
                    assertThat(comment.get("author").get("displayName").asString()).isEqualTo("Sport Fan");
                    assertThat(comment.get("replyCount").asLong()).isZero();
                    assertThat(response.body())
                            .doesNotContain(ownerLogin, deputyLogin, memberLogin, "@example.com");
                    Map<String, Object> row = jdbcTemplate.queryForMap("SELECT THREAD_ID, PARENT_ID, AUTHOR_ID, "
                                    + "CREATED_BY_OBJECT_ID, VALID, EDITED_AT FROM T_DISCUSSION_COMMENT WHERE ID = ?",
                            comment.get("id").asLong());
                    assertThat(row).containsEntry("THREAD_ID", place.threadId())
                            .containsEntry("PARENT_ID", null)
                            .containsEntry("AUTHOR_ID", caller.getValue())
                            .containsEntry("CREATED_BY_OBJECT_ID", caller.getValue())
                            .containsEntry("VALID", true)
                            .containsEntry("EDITED_AT", null);
                }
            }
        }
    }

    @Test
    void newCommentIsListedFirstAndLooksTheSame() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            Place place = place(groupId, ownerId);
            Place otherThread = place(groupId, ownerId);
            long olderId = data.comment(place.threadId(), null, ownerId, "Older", EARLIER);
            OffsetDateTime before = OffsetDateTime.now(ZoneOffset.UTC);

            JsonNode created = http.json(create(owner, place, text("Kdo vezme míče?")));

            OffsetDateTime after = OffsetDateTime.now(ZoneOffset.UTC);
            JsonNode listed = listed(owner, place);
            assertThat(listed.size()).isEqualTo(2);
            assertThat(listed.get(0)).isEqualTo(created);
            assertThat(listed.get(1).get("id").asLong()).isEqualTo(olderId);
            assertThat(listed(owner, otherThread).size()).isZero();
            String createdAt = created.get("createdAt").asString();
            assertThat(createdAt).endsWith("Z");
            assertThat(OffsetDateTime.parse(createdAt))
                    .isBetween(before.minus(1, ChronoUnit.MILLIS), after.plus(1, ChronoUnit.MILLIS));
        }
    }

    @Test
    void textIsStrippedAndStoredVerbatim() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);

            for (String expected : List.of("Příliš žluťoučký kůň 🏐\n\n\t<script>alert(1)</script> & **míče**",
                    "a", "x".repeat(2000)))
            {
                HttpResponse<String> response = create(owner, place, text(" \n" + expected + "\t \n"));

                assertThat(jdbcTemplate.queryForObject("SELECT CONTENT FROM T_DISCUSSION_COMMENT WHERE ID = ?",
                        String.class, createdId(response))).isEqualTo(expected);
                assertThat(http.json(response).get("content").asString()).isEqualTo(expected);
            }
        }
    }

    @Test
    void sameTextsCreateSeparateComments() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);

            long first = createdId(create(owner, place, text("Beru síť.")));
            long second = createdId(create(owner, place, text("Beru síť.")));

            assertThat(listed(owner, place).valueStream().map(comment -> comment.get("id").asLong()))
                    .containsExactly(second, first);
        }
    }

    @Test
    void invalidTextsAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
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
                assertProblem(create(owner, place, invalid.getKey()), 400, INVALID_REQUEST, invalid.getValue());
            }

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * An existing comment of the thread is sent as the parent, so only the rejected property prevents a reply.
     */
    @Test
    void malformedRequestsAndForgedPropertiesAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
            long parentId = data.comment(place.threadId(), null, ownerId, "Parent", EARLIER);
            // The first entry is a request without any body.
            List<String> bodies = Arrays.asList(null, "null", "[]", "{\"content\":", "{\"content\":{}}",
                    "{\"content\":\"Sraz\",\"parentId\":" + parentId + "}",
                    "{\"content\":\"Sraz\",\"parentId\":null}",
                    "{\"content\":\"Sraz\",\"threadId\":1}",
                    "{\"content\":\"Sraz\",\"discussionId\":1}",
                    "{\"content\":\"Sraz\",\"authorId\":1,\"createdAt\":\"2026-12-20T17:05:00Z\",\"valid\":false,"
                            + "\"editedAt\":null}");
            String notNumeric = place.commentsPath().replace("/threads/" + place.threadId(), "/threads/abc");
            long before = comments();

            for (String body : bodies)
            {
                HttpResponse<String> response = create(owner, place, body);

                assertProblem(response, 400, INVALID_REQUEST, "Request body is invalid.");
                assertThat(response.body()).doesNotContain("parentId", "authorId", "Sraz");
            }
            assertProblem(http.send(owner, "POST", notNumeric, text("Sraz"), http.csrf(owner)), 400, INVALID_REQUEST,
                    "Identifiers must be numbers.");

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
            Place place = place(createGroup(owner, "PUBLIC"), ownerId);
            long before = comments();

            assertThat(create(anonymous, place, text("Sraz")).statusCode()).isEqualTo(401);
            assertThat(http.send(anonymous, "POST", place.commentsPath(), text("Sraz"), null).statusCode())
                    .isEqualTo(403);
            assertThat(http.send(owner, "POST", place.commentsPath(), text("Sraz"), null).statusCode())
                    .isEqualTo(403);

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * The stranger may comment in a group of their own. The answer does not depend on whether the thread exists or on
     * the submitted text, and even a thread of the stranger's own group does not help.
     */
    @Test
    void nonMembersLearnNothingAboutTheDiscussion() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient stranger = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long strangerId = data.userId(register(stranger, "stranger"));
            Place publicPlace = place(createGroup(owner, "PUBLIC"), ownerId);
            Place privatePlace = place(createGroup(owner, "PRIVATE"), ownerId);
            Place ownPlace = place(createGroup(stranger, "PUBLIC"), strangerId);
            createdId(create(stranger, ownPlace, text("Sraz")));
            long before = comments();

            for (String body : List.of(text("Sraz"), "{}"))
            {
                for (long threadId : List.of(publicPlace.threadId(), ownPlace.threadId(), Long.MAX_VALUE))
                {
                    assertProblem(create(stranger, publicPlace.inThread(threadId), body), 403,
                            "Operation not allowed", CONTRIBUTION_DENIED);
                }
                for (long threadId : List.of(privatePlace.threadId(), ownPlace.threadId(), Long.MAX_VALUE))
                {
                    assertProblem(create(stranger, privatePlace.inThread(threadId), body), 404, "Group not found",
                            "Group not found.");
                }
            }

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * The membership changes between two requests of the same session, as if a form had been left open. Organizing an
     * event of the group gives no right to its discussion either.
     */
    @Test
    void endedOrInvalidMembershipGivesNoRightButCommentsStay() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long memberId = data.userId(register(member, "member"));
            Place publicPlace = place(createGroup(owner, "PUBLIC"), ownerId);
            Place privatePlace = place(createGroup(owner, "PRIVATE"), ownerId);
            Place invalidMembership = place(createGroup(owner, "PUBLIC"), ownerId);
            for (Place place : List.of(publicPlace, privatePlace, invalidMembership))
            {
                data.addMembership(place.groupId(), memberId, "MEMBER");
                data.event(place.groupId(), memberId, "Training");
                createdId(create(member, place, text("Sraz")));
            }

            data.endMembership(publicPlace.groupId(), memberId);
            data.endMembership(privatePlace.groupId(), memberId);
            jdbcTemplate.update("UPDATE T_GROUP_MEMBERSHIP SET VALID = FALSE WHERE GROUP_ID = ? AND USER_ID = ?",
                    invalidMembership.groupId(), memberId);
            long before = comments();

            assertProblem(create(member, publicPlace, text("Sraz")), 403, "Operation not allowed",
                    CONTRIBUTION_DENIED);
            assertProblem(create(member, privatePlace, text("Sraz")), 404, "Group not found", "Group not found.");
            assertProblem(create(member, invalidMembership, text("Sraz")), 403, "Operation not allowed",
                    CONTRIBUTION_DENIED);
            assertThat(comments()).isEqualTo(before);
            assertThat(listed(owner, privatePlace).get(0).get("author").get("id").asLong()).isEqualTo(memberId);
        }
    }

    @Test
    void inactiveMemberIsRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
            jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE ID = ?", ownerId);
            long before = comments();

            // The security filter rejects a blocked session before the controller and writes its own detail.
            HttpResponse<String> response = create(owner, place, text("Sraz"));

            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(http.json(response).get("title").asString()).isEqualTo("User account not active");
            assertThat(comments()).isEqualTo(before);
        }
    }

    @Test
    void invalidGroupIsNotFoundAndKeepsItsComments() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PUBLIC"), ownerId);
            createdId(create(owner, place, text("Sraz")));
            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", place.groupId());
            long before = comments();

            assertProblem(create(owner, place, text("Sraz")), 404, "Group not found", "Group not found.");

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * The caller may contribute to every one of these discussions, so only the place of the thread decides.
     */
    @Test
    void threadMustBelongToTheDiscussionOfTheGroup() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            Place place = place(groupId, ownerId);
            long threadOfAnEvent = data.thread(
                    data.eventDiscussion(data.event(groupId, ownerId, "Training"), ownerId), ownerId, "Event", EARLIER);
            long threadOfOtherGroup = place(createGroup(owner, "PRIVATE"), ownerId).threadId();
            long invalidThread = place(groupId, ownerId).threadId();
            jdbcTemplate.update("UPDATE T_DISCUSSION_THREAD SET VALID = FALSE WHERE ID = ?", invalidThread);
            Place invalidDiscussion = place(createGroup(owner, "PRIVATE"), ownerId);
            jdbcTemplate.update("UPDATE T_DISCUSSION SET VALID = FALSE WHERE GROUP_ID = ?",
                    invalidDiscussion.groupId());
            long withoutDiscussion = createGroup(owner, "PRIVATE");
            jdbcTemplate.update("DELETE FROM T_DISCUSSION WHERE GROUP_ID = ?", withoutDiscussion);
            createdId(create(owner, place, text("Sraz")));
            long before = comments();
            long discussionsBefore = count("SELECT COUNT(*) FROM T_DISCUSSION");

            for (Place target : List.of(place.inThread(threadOfAnEvent), place.inThread(threadOfOtherGroup),
                    place.inThread(invalidThread), place.inThread(Long.MAX_VALUE), invalidDiscussion,
                    new Place(withoutDiscussion, place.threadId())))
            {
                assertProblem(create(owner, target, text("Sraz")), 404, "Thread not found", "Thread not found.");
                assertProblem(create(owner, target, text(" ")), 400, INVALID_REQUEST,
                        "Comment content must not be blank.");
            }

            assertThat(comments()).isEqualTo(before);
            assertThat(count("SELECT COUNT(*) FROM T_DISCUSSION")).isEqualTo(discussionsBefore);
        }
    }

    @Test
    void commentingDoesNotChangeTheGroupAndItsThread() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
            Map<String, Object> group = row("T_GROUP", place.groupId());
            Map<String, Object> thread = row("T_DISCUSSION_THREAD", place.threadId());

            createdId(create(owner, place, text("Sraz")));

            assertThat(row("T_GROUP", place.groupId())).isEqualTo(group);
            assertThat(row("T_DISCUSSION_THREAD", place.threadId())).isEqualTo(thread);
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
        return createdId(http.send(owner, "POST", "/api/v1/groups",
                "{\"name\":\"Florbal\",\"visibility\":\"" + visibility + "\"}", http.csrf(owner)));
    }

    /**
     * Inserts an empty thread into the discussion the group got when it was founded.
     */
    private Place place(long groupId, long authorId)
    {
        return new Place(groupId, data.thread(data.discussionOfGroup(groupId), authorId, "Vybavení", EARLIER));
    }

    private String text(String content)
    {
        return mapper.writeValueAsString(Collections.singletonMap("content", content));
    }

    private HttpResponse<String> create(HttpClient client, Place place, @Nullable String body) throws Exception
    {
        return http.send(client, "POST", place.commentsPath(), body, http.csrf(client));
    }

    private long createdId(HttpResponse<String> response)
    {
        assertThat(response.statusCode()).isEqualTo(201);

        return http.json(response).get("id").asLong();
    }

    private JsonNode listed(HttpClient client, Place place) throws Exception
    {
        HttpResponse<String> response = http.get(client, place.commentsPath());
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

    private Map<String, Object> row(String table, long id)
    {
        return jdbcTemplate.queryForMap("SELECT * FROM " + table + " WHERE ID = ?", id);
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
     * Identifiers in the URL of a thread; the copy replaces the thread to point elsewhere.
     */
    private record Place(long groupId, long threadId)
    {
        private Place inThread(long otherThreadId)
        {
            return new Place(groupId, otherThreadId);
        }

        private String commentsPath()
        {
            return "/api/v1/groups/" + groupId + "/discussion/threads/" + threadId + "/comments";
        }
    }
}
