package cz.osu.sportmeet;

import cz.osu.sportmeet.support.DiscussionTestData;
import cz.osu.sportmeet.support.HttpTestSupport;
import org.jspecify.annotations.NullMarked;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTTP integration coverage for reading the discussion of an event and the list of its threads (US-07-01).
 * Discussion data is inserted directly, because the tests need exact times, invalidated records and comments.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class EventDiscussionHttpTest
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
    void everyMemberRoleReadsThreadsNewestFirst() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient deputy = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            String ownerLogin = register(owner, "owner");
            long ownerId = data.userId(ownerLogin);
            long groupId = createGroup(owner, "PRIVATE");
            String deputyLogin = register(deputy, "deputy");
            data.addMembership(groupId, data.userId(deputyLogin), "SECONDARY_OWNER");
            String memberLogin = register(member, "member");
            data.addMembership(groupId, data.userId(memberLogin), "MEMBER");
            long eventId = data.event(groupId, ownerId, "Training");
            long discussionId = data.eventDiscussion(eventId, ownerId);
            long older = data.thread(discussionId, ownerId, "Older", CREATED.minusHours(1));
            long first = data.thread(discussionId, ownerId, "First", CREATED);
            long second = data.thread(discussionId, ownerId, "Second", CREATED);

            for (HttpClient client : List.of(owner, deputy, member))
            {
                HttpResponse<String> response = http.get(client, path(groupId, eventId));

                assertThat(response.statusCode()).isEqualTo(200);
                JsonNode body = http.json(response);
                assertThat(body.get("eventId").asLong()).isEqualTo(eventId);
                assertThat(body.get("eventTitle").asString()).isEqualTo("Training");
                assertThat(body.get("discussionId").asLong()).isEqualTo(discussionId);
                assertThat(threadIds(body)).containsExactly(second, first, older);
                JsonNode thread = body.get("threads").get("content").get(0);
                assertThat(thread.get("title").asString()).isEqualTo("Second");
                assertThat(thread.get("author").get("id").asLong()).isEqualTo(ownerId);
                assertThat(thread.get("author").get("displayName").asString()).isEqualTo("Sport Fan");
                assertThat(thread.get("createdAt").asString()).isEqualTo("2026-12-20T17:05:00Z");
                assertThat(response.body())
                        .doesNotContain(ownerLogin, deputyLogin, memberLogin, "@example.com");
            }
        }
    }

    @Test
    void missingAndEmptyDiscussionAreDistinguishable() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = data.event(groupId, ownerId, "Training");

            JsonNode missing = ok(owner, path(groupId, eventId));
            assertThat(missing.has("discussionId")).isTrue();
            assertThat(missing.get("discussionId").isNull()).isTrue();
            assertThat(missing.get("threads").get("content")).isEmpty();
            assertThat(missing.get("threads").get("totalElements").asLong()).isZero();
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_DISCUSSION WHERE EVENT_ID = ?",
                    Integer.class, eventId)).isZero();

            long discussionId = data.eventDiscussion(eventId, ownerId);

            JsonNode empty = ok(owner, path(groupId, eventId));
            assertThat(empty.get("discussionId").asLong()).isEqualTo(discussionId);
            assertThat(empty.get("threads").get("content")).isEmpty();
        }
    }

    @Test
    void threadsArePaged() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = data.event(groupId, ownerId, "Training");
            long discussionId = data.eventDiscussion(eventId, ownerId);
            long first = data.thread(discussionId, ownerId, "First", CREATED);
            long second = data.thread(discussionId, ownerId, "Second", CREATED.plusMinutes(1));
            long third = data.thread(discussionId, ownerId, "Third", CREATED.plusMinutes(2));

            JsonNode page = ok(owner, path(groupId, eventId) + "?size=2");
            assertThat(threadIds(page)).containsExactly(third, second);
            assertThat(page.get("threads").get("page").asInt()).isZero();
            assertThat(page.get("threads").get("size").asInt()).isEqualTo(2);
            assertThat(page.get("threads").get("totalElements").asLong()).isEqualTo(3);
            assertThat(page.get("threads").get("totalPages").asInt()).isEqualTo(2);
            assertThat(threadIds(ok(owner, path(groupId, eventId) + "?page=1&size=2"))).containsExactly(first);
        }
    }

    @Test
    void nonMembersLearnNothingAboutTheEvent() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient stranger = HttpTestSupport.newClient();
             HttpClient anonymous = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            register(stranger, "stranger");
            long publicGroup = createGroup(owner, "PUBLIC");
            long privateGroup = createGroup(owner, "PRIVATE");
            long publicEvent = data.event(publicGroup, ownerId, "Public training");
            long privateEvent = data.event(privateGroup, ownerId, "Private training");

            for (long eventId : new long[]{publicEvent, Long.MAX_VALUE})
            {
                assertProblem(http.get(stranger, path(publicGroup, eventId)), 403, "Operation not allowed",
                        "You are not allowed to read this discussion.");
            }
            for (long eventId : new long[]{privateEvent, Long.MAX_VALUE})
            {
                assertProblem(http.get(stranger, path(privateGroup, eventId)), 404, "Group not found",
                        "Group not found.");
            }
            assertThat(http.get(anonymous, path(publicGroup, publicEvent)).statusCode()).isEqualTo(401);
        }
    }

    @Test
    void formerMemberLosesAccess() throws Exception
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
            long publicEvent = data.event(publicGroup, ownerId, "Public training");
            long privateEvent = data.event(privateGroup, ownerId, "Private training");
            ok(member, path(publicGroup, publicEvent));
            ok(member, path(privateGroup, privateEvent));

            data.endMembership(publicGroup, memberId);
            data.endMembership(privateGroup, memberId);

            assertProblem(http.get(member, path(privateGroup, privateEvent)), 404, "Group not found",
                    "Group not found.");
            assertProblem(http.get(member, path(publicGroup, publicEvent)), 403, "Operation not allowed",
                    "You are not allowed to read this discussion.");
        }
    }

    /**
     * The caller is a member of the group in the URL, so each 404 comes from the event lookup itself.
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
            long validEvent = data.event(groupId, ownerId, "Valid");
            long invalidEvent = data.event(groupId, ownerId, "Invalidated");
            long foreignEvent = data.event(otherGroupId, ownerId, "Foreign");
            long eventOfInvalidGroup = data.event(invalidGroupId, ownerId, "Orphan");
            jdbcTemplate.update("UPDATE T_EVENT SET VALID = FALSE WHERE ID = ?", invalidEvent);
            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", invalidGroupId);
            ok(owner, path(groupId, validEvent));
            ok(owner, path(otherGroupId, foreignEvent));

            assertProblem(http.get(owner, path(invalidGroupId, eventOfInvalidGroup)), 404, "Group not found",
                    "Group not found.");
            assertProblem(http.get(owner, path(Long.MAX_VALUE, validEvent)), 404, "Group not found",
                    "Group not found.");
            for (long eventId : new long[]{invalidEvent, foreignEvent, Long.MAX_VALUE})
            {
                assertProblem(http.get(owner, path(groupId, eventId)), 404, "Event not found", "Event not found.");
            }
        }
    }

    @Test
    void cancelledAndCompletedEventsStayReadable() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");

            for (String status : List.of("CANCELLED", "COMPLETED"))
            {
                long eventId = data.event(groupId, ownerId, status);
                long threadId = data.thread(data.eventDiscussion(eventId, ownerId), ownerId, "Thread", CREATED);
                jdbcTemplate.update("UPDATE T_EVENT SET STATUS = ? WHERE ID = ?", status, eventId);

                assertThat(threadIds(ok(owner, path(groupId, eventId)))).containsExactly(threadId);
            }
        }
    }

    @Test
    void discussionsOfOtherContextsStaySeparate() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = data.event(groupId, ownerId, "Training");
            long otherEventId = data.event(groupId, ownerId, "Match");
            long threadId = data.thread(data.eventDiscussion(eventId, ownerId), ownerId, "Wanted", CREATED);
            data.thread(data.eventDiscussion(otherEventId, ownerId), ownerId, "Other event", CREATED);
            data.thread(data.groupDiscussion(groupId, ownerId), ownerId, "Group", CREATED);

            assertThat(threadIds(ok(owner, path(groupId, eventId)))).containsExactly(threadId);
        }
    }

    @Test
    void invalidRecordsAreHidden() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = data.event(groupId, ownerId, "Training");
            long discussionId = data.eventDiscussion(eventId, ownerId);
            long visible = data.thread(discussionId, ownerId, "Visible", CREATED);
            long hidden = data.thread(discussionId, ownerId, "Hidden", CREATED);
            jdbcTemplate.update("UPDATE T_DISCUSSION_THREAD SET VALID = FALSE WHERE ID = ?", hidden);

            JsonNode body = ok(owner, path(groupId, eventId));
            assertThat(threadIds(body)).containsExactly(visible);
            assertThat(body.get("threads").get("totalElements").asLong()).isEqualTo(1);

            jdbcTemplate.update("UPDATE T_DISCUSSION SET VALID = FALSE WHERE ID = ?", discussionId);

            JsonNode withoutDiscussion = ok(owner, path(groupId, eventId));
            assertThat(withoutDiscussion.get("discussionId").isNull()).isTrue();
            assertThat(withoutDiscussion.get("threads").get("content")).isEmpty();
        }
    }

    @Test
    void malformedRequestsAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = data.event(groupId, ownerId, "Training");

            for (String eventValue : List.of("abc", "99999999999999999999"))
            {
                assertProblem(http.get(owner, "/api/v1/groups/" + groupId + "/events/" + eventValue + "/discussion"),
                        400, "Invalid discussion request", "Identifiers must be numbers.");
            }
            assertProblem(http.get(owner, path(groupId, eventId) + "?page=x"), 400, "Invalid discussion request",
                    "Paging parameters must be numbers.");
            for (String query : List.of("?size=0", "?size=101"))
            {
                assertProblem(http.get(owner, path(groupId, eventId) + query), 400, "Invalid discussion request",
                        "Page size must be between 1 and 100.");
            }
        }
    }

    @Test
    void duplicateValidDiscussionsFailWithoutDetails() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = data.event(groupId, ownerId, "Training");
            data.thread(data.eventDiscussion(eventId, ownerId), ownerId, "Secret one", CREATED);
            data.thread(data.eventDiscussion(eventId, ownerId), ownerId, "Secret two", CREATED);

            HttpResponse<String> response = http.get(owner, path(groupId, eventId));

            assertThat(response.statusCode()).isEqualTo(500);
            assertThat(response.body()).doesNotContain("IllegalState", "Secret one", "Secret two");
        }
    }

    @Test
    void readingChangesNothing() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = data.event(groupId, ownerId, "Training");
            data.thread(data.eventDiscussion(eventId, ownerId), ownerId, "Thread", CREATED);
            List<Long> before = state(groupId);

            ok(owner, path(groupId, eventId));

            assertThat(state(groupId)).isEqualTo(before);
        }
    }

    @Test
    void inactiveMemberIsRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = data.event(groupId, ownerId, "Training");
            jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE ID = ?", ownerId);

            // The security filter rejects a blocked session before the controller and writes its own detail.
            HttpResponse<String> response = http.get(owner, path(groupId, eventId));

            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(http.json(response).get("title").asString()).isEqualTo("User account not active");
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
        assertThat(response.statusCode()).isEqualTo(201);

        return http.json(response).get("id").asLong();
    }

    private static String path(long groupId, long eventId)
    {
        return "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion";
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

    private static List<Long> threadIds(JsonNode body)
    {
        return body.get("threads").get("content").valueStream().map(thread -> thread.get("id").asLong()).toList();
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
}
