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
 * HTTP integration coverage for founding a thread in the discussion of a group (US-07-07).
 * Groups are founded through the API, so they get their discussion the same way as in the application.
 * Every rejected request is checked to have written nothing.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GroupThreadCreationHttpTest
{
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
    void everyMemberRoleCreatesThreadInPublicAndPrivateGroup() throws Exception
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
                long groupId = createGroup(owner, visibility);
                data.addMembership(groupId, deputyId, "SECONDARY_OWNER");
                data.addMembership(groupId, memberId, "MEMBER");

                for (Map.Entry<HttpClient, Long> caller : List.of(Map.entry(owner, ownerId),
                        Map.entry(deputy, deputyId), Map.entry(member, memberId)))
                {
                    OffsetDateTime before = OffsetDateTime.now(ZoneOffset.UTC);
                    HttpResponse<String> response = create(caller.getKey(), groupId, titled("Vybavení"));
                    OffsetDateTime after = OffsetDateTime.now(ZoneOffset.UTC);

                    assertThat(response.statusCode()).isEqualTo(201);
                    JsonNode thread = http.json(response);
                    long threadId = thread.get("id").asLong();
                    long callerId = caller.getValue();
                    assertThat(response.headers().firstValue("Location"))
                            .contains(threadsPath(groupId) + "/" + threadId);
                    assertThat(thread.propertyNames()).containsExactlyInAnyOrder("id", "title", "author", "createdAt");
                    assertThat(thread.get("title").asString()).isEqualTo("Vybavení");
                    assertThat(thread.get("author").get("id").asLong()).isEqualTo(callerId);
                    assertThat(thread.get("author").get("displayName").asString()).isEqualTo("Sport Fan");
                    assertThat(thread.get("createdAt").asString()).endsWith("Z");
                    assertThat(OffsetDateTime.parse(thread.get("createdAt").asString()))
                            .isBetween(before.minus(1, ChronoUnit.MILLIS), after.plus(1, ChronoUnit.MILLIS));
                    assertThat(response.body())
                            .doesNotContain(ownerLogin, deputyLogin, memberLogin, "@example.com");

                    Map<String, Object> row = jdbcTemplate.queryForMap("SELECT DISCUSSION_ID, AUTHOR_ID, "
                            + "CREATED_BY_OBJECT_ID, VALID FROM T_DISCUSSION_THREAD WHERE ID = ?", threadId);
                    assertThat(row.get("DISCUSSION_ID")).isEqualTo(data.discussionOfGroup(groupId));
                    assertThat(row.get("AUTHOR_ID")).isEqualTo(callerId);
                    assertThat(row.get("CREATED_BY_OBJECT_ID")).isEqualTo(callerId);
                    assertThat(row.get("VALID")).isEqualTo(true);
                    assertThat(count("SELECT COUNT(*) FROM T_DISCUSSION_COMMENT WHERE THREAD_ID = " + threadId))
                            .isZero();
                }
            }
        }
    }

    /**
     * A new group has exactly one discussion, which belongs to no event and was created by the founder.
     */
    @Test
    void newGroupHasItsOwnDiscussion() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");

            Map<String, Object> discussion = jdbcTemplate.queryForMap(
                    "SELECT EVENT_ID, VALID, CREATED_BY_OBJECT_ID FROM T_DISCUSSION WHERE GROUP_ID = ?", groupId);

            assertThat(discussion.get("EVENT_ID")).isNull();
            assertThat(discussion.get("VALID")).isEqualTo(true);
            assertThat(discussion.get("CREATED_BY_OBJECT_ID")).isEqualTo(ownerId);
        }
    }

    @Test
    void titleIsNormalizedAndStoredVerbatim() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            register(owner, "owner");
            long groupId = createGroup(owner, "PRIVATE");

            for (String expected : List.of("a", "Příliš <b>žluťoučký</b> 🏐", "ž".repeat(150)))
            {
                HttpResponse<String> response = create(owner, groupId, titled("  " + expected + " \n"));

                assertThat(response.statusCode()).isEqualTo(201);
                JsonNode thread = http.json(response);
                assertThat(thread.get("title").asString()).isEqualTo(expected);
                assertThat(jdbcTemplate.queryForObject("SELECT TITLE FROM T_DISCUSSION_THREAD WHERE ID = ?",
                        String.class, thread.get("id").asLong())).isEqualTo(expected);
            }
        }
    }

    @Test
    void sameTitlesCreateSeparateThreads() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            register(owner, "owner");
            long groupId = createGroup(owner, "PRIVATE");

            long first = createdId(create(owner, groupId, titled("Vybavení")));
            long second = createdId(create(owner, groupId, titled("Vybavení")));

            assertThat(second).isNotEqualTo(first);
            assertThat(threadIds(data.discussionOfGroup(groupId))).containsExactlyInAnyOrder(first, second);
        }
    }

    /**
     * Discussions of the group, of its event and of another group each keep their own threads.
     */
    @Test
    void threadStaysInTheDiscussionOfItsGroup() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long otherGroupId = createGroup(owner, "PRIVATE");
            long eventId = data.event(groupId, ownerId, "Training");
            long eventDiscussionId = data.eventDiscussion(eventId, ownerId);

            long threadId = createdId(create(owner, groupId, titled("Vybavení")));
            long otherThreadId = createdId(create(owner, otherGroupId, titled("Doprava")));

            assertThat(threadIds(data.discussionOfGroup(groupId))).containsExactly(threadId);
            assertThat(threadIds(data.discussionOfGroup(otherGroupId))).containsExactly(otherThreadId);
            assertThat(threadIds(eventDiscussionId)).isEmpty();
            JsonNode eventDiscussion = http.json(
                    http.get(owner, "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion"));
            assertThat(eventDiscussion.get("threads").get("content").isEmpty()).isTrue();
        }
    }

    @Test
    void invalidTitlesAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            register(owner, "owner");
            long groupId = createGroup(owner, "PRIVATE");
            Map<String, String> detailByBody = Map.of(
                    "{}", "Thread title is required.",
                    "{\"title\":null}", "Thread title is required.",
                    titled(""), "Thread title must not be blank.",
                    titled(" \t\n "), "Thread title must not be blank.",
                    titled("\u200B"), "Thread title must not be blank.",
                    titled("a\tb"), "Thread title must not contain control characters.",
                    titled("a\nb"), "Thread title must not contain control characters.",
                    titled("a".repeat(151)), "Thread title is too long.");
            List<Long> before = rows();

            for (Map.Entry<String, String> invalid : detailByBody.entrySet())
            {
                assertProblem(create(owner, groupId, invalid.getKey()), 400, INVALID_REQUEST, invalid.getValue());
            }

            assertThat(rows()).isEqualTo(before);
        }
    }

    /**
     * Values decided by the server are refused, so that a client cannot assume they were applied.
     */
    @Test
    void malformedBodiesAndForgedValuesAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            register(owner, "owner");
            long groupId = createGroup(owner, "PRIVATE");
            // The first entry is a request without any body.
            List<String> bodies = Arrays.asList(null, "null", "[]", "{\"title\":", "{\"title\":[\"a\"]}",
                    "{\"title\":\"Doprava\",\"id\":1}",
                    "{\"title\":\"Doprava\",\"authorId\":1}",
                    "{\"title\":\"Doprava\",\"userId\":1}",
                    "{\"title\":\"Doprava\",\"createdAt\":\"2026-12-20T17:05:00Z\"}",
                    "{\"title\":\"Doprava\",\"discussionId\":1}",
                    "{\"title\":\"Doprava\",\"groupId\":1}",
                    "{\"title\":\"Doprava\",\"eventId\":1}",
                    "{\"title\":\"Doprava\",\"valid\":false}");
            List<Long> before = rows();

            for (String body : bodies)
            {
                assertProblem(create(owner, groupId, body), 400, INVALID_REQUEST, "Request body is invalid.");
            }
            assertProblem(http.send(owner, "POST", "/api/v1/groups/abc/discussion/threads", titled("Doprava"),
                    http.csrf(owner)), 400, INVALID_REQUEST, "Identifiers must be numbers.");

            assertThat(rows()).isEqualTo(before);
        }
    }

    @Test
    void authenticationAndCsrfAreRequired() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient anonymous = HttpTestSupport.newClient())
        {
            register(owner, "owner");
            long groupId = createGroup(owner, "PUBLIC");
            String path = threadsPath(groupId);
            List<Long> before = rows();

            assertThat(create(anonymous, groupId, titled("Doprava")).statusCode()).isEqualTo(401);
            assertThat(http.send(anonymous, "POST", path, titled("Doprava"), null).statusCode()).isEqualTo(403);
            assertThat(http.send(owner, "POST", path, titled("Doprava"), null).statusCode()).isEqualTo(403);

            assertThat(rows()).isEqualTo(before);
        }
    }

    /**
     * Membership in another group, even as its owner, gives no right here. The answer does not depend on the title.
     */
    @Test
    void nonMembersCannotCreateThread() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient stranger = HttpTestSupport.newClient())
        {
            register(owner, "owner");
            long publicGroup = createGroup(owner, "PUBLIC");
            long privateGroup = createGroup(owner, "PRIVATE");
            register(stranger, "stranger");
            createdId(create(stranger, createGroup(stranger, "PUBLIC"), titled("Doprava")));
            List<Long> before = rows();

            for (String body : List.of(titled("Doprava"), "{}"))
            {
                assertProblem(create(stranger, publicGroup, body), 403, "Operation not allowed",
                        CONTRIBUTION_DENIED);
                assertProblem(create(stranger, privateGroup, body), 404, "Group not found", "Group not found.");
                assertProblem(create(stranger, Long.MAX_VALUE, body), 404, "Group not found", "Group not found.");
            }

            assertThat(rows()).isEqualTo(before);
        }
    }

    /**
     * The right is checked for every request: the same signed-in client loses it when the membership changes.
     */
    @Test
    void endedOrInvalidMembershipGivesNoRight() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            register(owner, "owner");
            long memberId = data.userId(register(member, "member"));
            long publicGroup = createGroup(owner, "PUBLIC");
            long privateGroup = createGroup(owner, "PRIVATE");
            long invalidMembershipGroup = createGroup(owner, "PUBLIC");
            for (long groupId : new long[]{publicGroup, privateGroup, invalidMembershipGroup})
            {
                data.addMembership(groupId, memberId, "MEMBER");
                createdId(create(member, groupId, titled("Doprava")));
            }

            data.endMembership(publicGroup, memberId);
            data.endMembership(privateGroup, memberId);
            jdbcTemplate.update("UPDATE T_GROUP_MEMBERSHIP SET VALID = FALSE WHERE GROUP_ID = ? AND USER_ID = ?",
                    invalidMembershipGroup, memberId);
            List<Long> before = rows();

            assertProblem(create(member, publicGroup, titled("Doprava")), 403, "Operation not allowed",
                    CONTRIBUTION_DENIED);
            assertProblem(create(member, privateGroup, titled("Doprava")), 404, "Group not found",
                    "Group not found.");
            assertProblem(create(member, invalidMembershipGroup, titled("Doprava")), 403, "Operation not allowed",
                    CONTRIBUTION_DENIED);
            assertThat(rows()).isEqualTo(before);
        }
    }

    @Test
    void inactiveMemberIsRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE ID = ?", ownerId);
            List<Long> before = rows();

            // The security filter rejects a blocked session before the controller and writes its own detail.
            HttpResponse<String> response = create(owner, groupId, titled("Doprava"));

            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(http.json(response).get("title").asString()).isEqualTo("User account not active");
            assertThat(rows()).isEqualTo(before);
        }
    }

    /**
     * An invalidated group refuses even its owner, but keeps the threads it already has.
     */
    @Test
    void invalidGroupIsNotFoundAndKeepsItsThreads() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            register(owner, "owner");
            long groupId = createGroup(owner, "PUBLIC");
            long threadId = createdId(create(owner, groupId, titled("Doprava")));
            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", groupId);
            List<Long> before = rows();

            for (String body : List.of(titled("Doprava"), titled("   ")))
            {
                assertProblem(create(owner, groupId, body), 404, "Group not found", "Group not found.");
            }

            assertThat(rows()).isEqualTo(before);
            assertThat(threadIds(data.discussionOfGroup(groupId))).containsExactly(threadId);
        }
    }

    /**
     * A group founded before discussions existed has none, and founding a thread does not create it. An invalidated
     * discussion does not count either.
     */
    @Test
    void groupWithoutValidDiscussionIsNotFound() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            register(owner, "owner");
            long withoutDiscussion = createGroup(owner, "PRIVATE");
            long invalidated = createGroup(owner, "PRIVATE");
            jdbcTemplate.update("DELETE FROM T_DISCUSSION WHERE GROUP_ID = ?", withoutDiscussion);
            jdbcTemplate.update("UPDATE T_DISCUSSION SET VALID = FALSE WHERE GROUP_ID = ?", invalidated);
            List<Long> before = rows();

            for (long groupId : new long[]{withoutDiscussion, invalidated})
            {
                assertProblem(create(owner, groupId, titled("Doprava")), 404, "Discussion not found",
                        "Discussion not found.");
                assertProblem(create(owner, groupId, titled("   ")), 400, INVALID_REQUEST,
                        "Thread title must not be blank.");
            }

            assertThat(rows()).isEqualTo(before);
        }
    }

    @Test
    void creatingThreadDoesNotChangeTheGroup() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            register(owner, "owner");
            long groupId = createGroup(owner, "PRIVATE");
            String version = "SELECT VERSION FROM T_GROUP WHERE ID = " + groupId;
            long before = count(version);

            createdId(create(owner, groupId, titled("Doprava")));

            assertThat(count(version)).isEqualTo(before);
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
        HttpResponse<String> response = http.send(owner, "POST", "/api/v1/groups",
                "{\"name\":\"Florbal\",\"visibility\":\"" + visibility + "\"}", http.csrf(owner));

        return createdId(response);
    }

    private String titled(String title)
    {
        return mapper.writeValueAsString(Collections.singletonMap("title", title));
    }

    private static String threadsPath(long groupId)
    {
        return "/api/v1/groups/" + groupId + "/discussion/threads";
    }

    private HttpResponse<String> create(HttpClient client, long groupId, @Nullable String body) throws Exception
    {
        return http.send(client, "POST", threadsPath(groupId), body, http.csrf(client));
    }

    private long createdId(HttpResponse<String> response)
    {
        assertThat(response.statusCode()).isEqualTo(201);

        return http.json(response).get("id").asLong();
    }

    private List<Long> threadIds(long discussionId)
    {
        return jdbcTemplate.queryForList("SELECT ID FROM T_DISCUSSION_THREAD WHERE DISCUSSION_ID = ?", Long.class,
                discussionId);
    }

    private void assertProblem(HttpResponse<String> response, int status, String title, String detail)
    {
        assertThat(response.statusCode()).isEqualTo(status);
        JsonNode problem = http.json(response);
        assertThat(problem.get("title").asString()).isEqualTo(title);
        assertThat(problem.get("detail").asString()).isEqualTo(detail);
    }

    private List<Long> rows()
    {
        return List.of(
                count("SELECT COUNT(*) FROM T_DISCUSSION"),
                count("SELECT COUNT(*) FROM T_DISCUSSION_THREAD"));
    }

    private long count(String sql)
    {
        Long value = jdbcTemplate.queryForObject(sql, Long.class);

        return value == null ? 0 : value;
    }
}
