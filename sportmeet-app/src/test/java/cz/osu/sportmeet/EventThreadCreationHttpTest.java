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
 * HTTP integration coverage for founding a thread in the discussion of an event (US-07-02).
 * Every rejected request is checked to have written nothing.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class EventThreadCreationHttpTest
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
    void everyMemberRoleCreatesThread() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient deputy = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            String ownerLogin = register(owner, "owner");
            long ownerId = data.userId(ownerLogin);
            long groupId = createGroup(owner, "PRIVATE");
            String deputyLogin = register(deputy, "deputy");
            long deputyId = data.userId(deputyLogin);
            data.addMembership(groupId, deputyId, "SECONDARY_OWNER");
            String memberLogin = register(member, "member");
            long memberId = data.userId(memberLogin);
            data.addMembership(groupId, memberId, "MEMBER");
            long eventId = createEvent(owner, groupId);

            for (Map.Entry<HttpClient, Long> caller : List.of(Map.entry(owner, ownerId),
                    Map.entry(deputy, deputyId), Map.entry(member, memberId)))
            {
                HttpResponse<String> response = create(caller.getKey(), groupId, eventId, titled("Doprava"));

                assertThat(response.statusCode()).isEqualTo(201);
                JsonNode thread = http.json(response);
                long threadId = thread.get("id").asLong();
                long callerId = caller.getValue();
                assertThat(response.headers().firstValue("Location"))
                        .contains(threadsPath(groupId, eventId) + "/" + threadId);
                assertThat(thread.get("title").asString()).isEqualTo("Doprava");
                assertThat(thread.get("author").get("id").asLong()).isEqualTo(callerId);
                assertThat(thread.get("author").get("displayName").asString()).isEqualTo("Sport Fan");
                Map<String, Object> row = jdbcTemplate.queryForMap(
                        "SELECT AUTHOR_ID, CREATED_BY_OBJECT_ID, VALID FROM T_DISCUSSION_THREAD WHERE ID = ?",
                        threadId);
                assertThat(row.get("AUTHOR_ID")).isEqualTo(callerId);
                assertThat(row.get("CREATED_BY_OBJECT_ID")).isEqualTo(callerId);
                assertThat(row.get("VALID")).isEqualTo(true);
                assertThat(count("SELECT COUNT(*) FROM T_DISCUSSION_COMMENT WHERE THREAD_ID = " + threadId))
                        .isZero();
                assertThat(response.body())
                        .doesNotContain(ownerLogin, deputyLogin, memberLogin, "@example.com");
            }
        }
    }

    @Test
    void newThreadLooksTheSameInTheList() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = eventWithDiscussion(groupId, ownerId);
            OffsetDateTime before = OffsetDateTime.now(ZoneOffset.UTC);

            HttpResponse<String> response = create(owner, groupId, eventId, titled("Doprava"));

            OffsetDateTime after = OffsetDateTime.now(ZoneOffset.UTC);
            assertThat(response.statusCode()).isEqualTo(201);
            JsonNode created = http.json(response);
            assertThat(created).isEqualTo(listedThreads(owner, groupId, eventId).get(0));
            String createdAt = created.get("createdAt").asString();
            assertThat(createdAt).endsWith("Z");
            assertThat(OffsetDateTime.parse(createdAt))
                    .isBetween(before.minus(1, ChronoUnit.MILLIS), after.plus(1, ChronoUnit.MILLIS));
        }
    }

    @Test
    void titleIsNormalizedAndStoredVerbatim() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = eventWithDiscussion(groupId, ownerId);
            String expected = "Příliš <b>žluťoučký</b> 🏐";

            HttpResponse<String> response = create(owner, groupId, eventId, titled("  " + expected + " \n"));

            assertThat(response.statusCode()).isEqualTo(201);
            JsonNode thread = http.json(response);
            assertThat(thread.get("title").asString()).isEqualTo(expected);
            assertThat(jdbcTemplate.queryForObject("SELECT TITLE FROM T_DISCUSSION_THREAD WHERE ID = ?",
                    String.class, thread.get("id").asLong())).isEqualTo(expected);
        }
    }

    @Test
    void sameTitlesCreateSeparateThreads() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = eventWithDiscussion(groupId, ownerId);

            long first = createdId(create(owner, groupId, eventId, titled("Doprava")));
            long second = createdId(create(owner, groupId, eventId, titled("Doprava")));

            assertThat(second).isNotEqualTo(first);
            assertThat(listedThreads(owner, groupId, eventId).valueStream()
                    .map(thread -> thread.get("id").asLong()))
                    .containsExactlyInAnyOrder(first, second);
        }
    }

    @Test
    void invalidTitlesAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = eventWithDiscussion(groupId, ownerId);
            Map<String, String> detailByBody = Map.of(
                    "{}", "Thread title is required.",
                    "{\"title\":null}", "Thread title is required.",
                    titled("   "), "Thread title must not be blank.",
                    titled("\u200B"), "Thread title must not be blank.",
                    titled("a\u0000b"), "Thread title must not contain control characters.",
                    titled("a".repeat(151)), "Thread title is too long.");
            List<Long> before = rows();

            for (Map.Entry<String, String> invalid : detailByBody.entrySet())
            {
                assertProblem(create(owner, groupId, eventId, invalid.getKey()), 400, INVALID_REQUEST,
                        invalid.getValue());
            }

            assertThat(rows()).isEqualTo(before);
        }
    }

    @Test
    void malformedBodiesAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = eventWithDiscussion(groupId, ownerId);
            // The first entry is a request without any body.
            List<String> bodies = Arrays.asList(null, "null", "[]", "\"Doprava\"", "{\"title\":",
                    "{\"title\":[\"a\"]}", "{\"title\":{}}", "{\"title\":\"Doprava\"} Doprava",
                    "{\"title\":\"Doprava\",\"authorId\":1}",
                    "{\"title\":\"Doprava\",\"createdAt\":\"2026-12-20T17:05:00Z\"}",
                    "{\"title\":\"Doprava\",\"discussionId\":1}",
                    "{\"title\":\"Doprava\",\"valid\":false}");
            List<Long> before = rows();

            for (String body : bodies)
            {
                HttpResponse<String> response = create(owner, groupId, eventId, body);

                assertProblem(response, 400, INVALID_REQUEST, "Request body is invalid.");
                assertThat(response.body()).doesNotContain("authorId", "Doprava");
            }

            assertThat(rows()).isEqualTo(before);
        }
    }

    @Test
    void nonNumericIdentifiersAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = eventWithDiscussion(groupId, ownerId);
            List<Long> before = rows();

            for (String path : List.of("/api/v1/groups/abc/events/" + eventId + "/discussion/threads",
                    "/api/v1/groups/" + groupId + "/events/99999999999999999999/discussion/threads"))
            {
                assertProblem(http.send(owner, "POST", path, titled("Doprava"), http.csrf(owner)), 400,
                        INVALID_REQUEST, "Identifiers must be numbers.");
            }

            assertThat(rows()).isEqualTo(before);
        }
    }

    @Test
    void authenticationAndCsrfAreRequired() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient anonymous = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PUBLIC");
            long eventId = eventWithDiscussion(groupId, ownerId);
            String path = threadsPath(groupId, eventId);
            List<Long> before = rows();

            assertThat(create(anonymous, groupId, eventId, titled("Doprava")).statusCode()).isEqualTo(401);
            assertThat(http.send(anonymous, "POST", path, titled("Doprava"), null).statusCode()).isEqualTo(403);
            assertThat(http.send(owner, "POST", path, titled("Doprava"), null).statusCode()).isEqualTo(403);

            assertThat(rows()).isEqualTo(before);
        }
    }

    @Test
    void nonMembersLearnNothingAboutTheEvent() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient stranger = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            register(stranger, "stranger");
            long publicGroup = createGroup(owner, "PUBLIC");
            long privateGroup = createGroup(owner, "PRIVATE");
            long publicEvent = eventWithDiscussion(publicGroup, ownerId);
            long privateEvent = eventWithDiscussion(privateGroup, ownerId);
            List<Long> before = rows();

            for (String body : List.of(titled("Doprava"), "{}"))
            {
                for (long eventId : new long[]{publicEvent, Long.MAX_VALUE})
                {
                    assertProblem(create(stranger, publicGroup, eventId, body), 403, "Operation not allowed",
                            CONTRIBUTION_DENIED);
                }
                for (long eventId : new long[]{privateEvent, Long.MAX_VALUE})
                {
                    assertProblem(create(stranger, privateGroup, eventId, body), 404, "Group not found",
                            "Group not found.");
                }
            }

            assertThat(rows()).isEqualTo(before);
        }
    }

    @Test
    void formerMemberCannotCreateThread() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long memberId = data.userId(register(member, "member"));
            long publicGroup = createGroup(owner, "PUBLIC");
            long privateGroup = createGroup(owner, "PRIVATE");
            data.addMembership(publicGroup, memberId, "MEMBER");
            data.addMembership(privateGroup, memberId, "MEMBER");
            long publicEvent = eventWithDiscussion(publicGroup, ownerId);
            long privateEvent = eventWithDiscussion(privateGroup, ownerId);
            createdId(create(member, publicGroup, publicEvent, titled("Doprava")));
            createdId(create(member, privateGroup, privateEvent, titled("Doprava")));

            data.endMembership(publicGroup, memberId);
            data.endMembership(privateGroup, memberId);
            List<Long> before = rows();

            assertProblem(create(member, privateGroup, privateEvent, titled("Doprava")), 404, "Group not found",
                    "Group not found.");
            assertProblem(create(member, publicGroup, publicEvent, titled("Doprava")), 403,
                    "Operation not allowed", CONTRIBUTION_DENIED);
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
            long eventId = eventWithDiscussion(groupId, ownerId);
            jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE ID = ?", ownerId);
            List<Long> before = rows();

            // The security filter rejects a blocked session before the controller and writes its own detail.
            HttpResponse<String> response = create(owner, groupId, eventId, titled("Doprava"));

            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(http.json(response).get("title").asString()).isEqualTo("User account not active");
            assertThat(rows()).isEqualTo(before);
        }
    }

    /**
     * The caller is a member of the group in the URL, so each event 404 comes from the event lookup itself.
     */
    @Test
    void invalidGroupAndEventAreNotFound() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long otherGroupId = createGroup(owner, "PRIVATE");
            long invalidGroupId = createGroup(owner, "PRIVATE");
            long validEvent = eventWithDiscussion(groupId, ownerId);
            long invalidEvent = eventWithDiscussion(groupId, ownerId);
            long foreignEvent = eventWithDiscussion(otherGroupId, ownerId);
            long eventOfInvalidGroup = eventWithDiscussion(invalidGroupId, ownerId);
            jdbcTemplate.update("UPDATE T_EVENT SET VALID = FALSE WHERE ID = ?", invalidEvent);
            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", invalidGroupId);
            createdId(create(owner, groupId, validEvent, titled("Doprava")));
            createdId(create(owner, otherGroupId, foreignEvent, titled("Doprava")));
            List<Long> before = rows();

            for (String body : List.of(titled("Doprava"), titled("   ")))
            {
                assertProblem(create(owner, invalidGroupId, eventOfInvalidGroup, body), 404, "Group not found",
                        "Group not found.");
                assertProblem(create(owner, Long.MAX_VALUE, validEvent, body), 404, "Group not found",
                        "Group not found.");
                for (long eventId : new long[]{invalidEvent, foreignEvent, Long.MAX_VALUE})
                {
                    assertProblem(create(owner, groupId, eventId, body), 404, "Event not found",
                            "Event not found.");
                }
            }

            assertThat(rows()).isEqualTo(before);
        }
    }

    @Test
    void cancelledAndCompletedEventsAcceptThreads() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");

            for (String status : List.of("CANCELLED", "COMPLETED"))
            {
                long eventId = eventWithDiscussion(groupId, ownerId);
                jdbcTemplate.update("UPDATE T_EVENT SET STATUS = ? WHERE ID = ?", status, eventId);

                createdId(create(owner, groupId, eventId, titled("Doprava")));
            }
        }
    }

    @Test
    void eventWithoutValidDiscussionIsNotFound() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long withoutDiscussion = data.event(groupId, ownerId, "Training");
            long invalidated = eventWithDiscussion(groupId, ownerId);
            jdbcTemplate.update("UPDATE T_DISCUSSION SET VALID = FALSE WHERE EVENT_ID = ?", invalidated);
            List<Long> before = rows();

            for (long eventId : new long[]{withoutDiscussion, invalidated})
            {
                assertProblem(create(owner, groupId, eventId, titled("Doprava")), 404, "Discussion not found",
                        "Discussion not found.");
                assertProblem(create(owner, groupId, eventId, titled("   ")), 400, INVALID_REQUEST,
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
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = eventWithDiscussion(groupId, ownerId);
            String version = "SELECT VERSION FROM T_GROUP WHERE ID = " + groupId;
            long before = count(version);

            createdId(create(owner, groupId, eventId, titled("Doprava")));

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

    /**
     * Creates an event through the API, so that it gets its discussion the same way as in the application.
     */
    private long createEvent(HttpClient owner, long groupId) throws Exception
    {
        OffsetDateTime start = OffsetDateTime.now(ZoneOffset.UTC).plusDays(3);
        String body = mapper.writeValueAsString(Map.of(
                "title", "Florbal",
                "place", "Sport hall",
                "startsAt", start.toString(),
                "endsAt", start.plusHours(2).toString(),
                "registrationDeadline", start.minusDays(1).toString()));

        return createdId(http.send(owner, "POST", "/api/v1/groups/" + groupId + "/events", body, http.csrf(owner)));
    }

    private long eventWithDiscussion(long groupId, long authorId)
    {
        long eventId = data.event(groupId, authorId, "Training");
        data.eventDiscussion(eventId, authorId);

        return eventId;
    }

    private String titled(String title)
    {
        return mapper.writeValueAsString(Collections.singletonMap("title", title));
    }

    private static String threadsPath(long groupId, long eventId)
    {
        return "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion/threads";
    }

    private HttpResponse<String> create(HttpClient client, long groupId, long eventId, @Nullable String body)
            throws Exception
    {
        return http.send(client, "POST", threadsPath(groupId, eventId), body, http.csrf(client));
    }

    private long createdId(HttpResponse<String> response)
    {
        assertThat(response.statusCode()).isEqualTo(201);

        return http.json(response).get("id").asLong();
    }

    private JsonNode listedThreads(HttpClient client, long groupId, long eventId) throws Exception
    {
        HttpResponse<String> response = http.get(client,
                "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion");
        assertThat(response.statusCode()).isEqualTo(200);

        return http.json(response).get("threads").get("content");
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
