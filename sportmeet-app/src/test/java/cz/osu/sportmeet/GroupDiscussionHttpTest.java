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
 * HTTP integration coverage for reading the discussion of a group and its threads (US-07-06).
 * Groups are founded through the API, so they get their discussion the same way as in the application. Threads are
 * mostly inserted directly, because the tests need exact times and invalidated records.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GroupDiscussionHttpTest
{
    private static final OffsetDateTime CREATED = OffsetDateTime.parse("2026-12-20T18:05:00+01:00");
    private static final String READING_DENIED = "You are not allowed to read this discussion.";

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
    void everyMemberRoleReadsThreadsOfPublicAndPrivateGroup() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient deputy = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            String ownerLogin = register(owner, "owner");
            long ownerId = data.userId(ownerLogin);
            String deputyLogin = register(deputy, "deputy");
            String memberLogin = register(member, "member");

            for (String visibility : List.of("PUBLIC", "PRIVATE"))
            {
                long groupId = createGroup(owner, visibility);
                data.addMembership(groupId, data.userId(deputyLogin), "SECONDARY_OWNER");
                data.addMembership(groupId, data.userId(memberLogin), "MEMBER");
                long discussionId = data.discussionOfGroup(groupId);
                long older = data.thread(discussionId, ownerId, "Older", CREATED.minusHours(1));
                long first = data.thread(discussionId, ownerId, "First", CREATED);
                long second = data.thread(discussionId, ownerId, "Second", CREATED);

                for (HttpClient client : List.of(owner, deputy, member))
                {
                    HttpResponse<String> response = http.get(client, path(groupId));

                    assertThat(response.statusCode()).isEqualTo(200);
                    JsonNode body = http.json(response);
                    assertThat(body.propertyNames())
                            .containsExactlyInAnyOrder("groupId", "discussionId", "threads");
                    assertThat(body.get("groupId").asLong()).isEqualTo(groupId);
                    assertThat(body.get("discussionId").asLong()).isEqualTo(discussionId);
                    assertThat(threadIds(body)).containsExactly(second, first, older);
                    JsonNode thread = body.get("threads").get("content").get(0);
                    assertThat(thread.propertyNames())
                            .containsExactlyInAnyOrder("id", "title", "author", "createdAt");
                    assertThat(thread.get("title").asString()).isEqualTo("Second");
                    assertThat(thread.get("author").propertyNames())
                            .containsExactlyInAnyOrder("id", "displayName");
                    assertThat(thread.get("author").get("id").asLong()).isEqualTo(ownerId);
                    assertThat(thread.get("author").get("displayName").asString()).isEqualTo("Sport Fan");
                    assertThat(thread.get("createdAt").asString()).isEqualTo("2026-12-20T17:05:00Z");
                    assertThat(response.body())
                            .doesNotContain(ownerLogin, deputyLogin, memberLogin, "@example.com");
                }
            }
        }
    }

    /**
     * A founded thread is listed with the same values as in the response to its founding.
     */
    @Test
    void foundedThreadIsListedToOtherMembers() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            register(owner, "owner");
            long groupId = createGroup(owner, "PRIVATE");
            data.addMembership(groupId, data.userId(register(member, "member")), "MEMBER");

            HttpResponse<String> founded = http.send(owner, "POST", path(groupId) + "/threads",
                    "{\"title\":\"Společné vybavení\"}", http.csrf(owner));

            assertThat(founded.statusCode()).isEqualTo(201);
            assertThat(ok(member, path(groupId)).get("threads").get("content").valueStream().toList())
                    .containsExactly(http.json(founded));
        }
    }

    /**
     * A new group has an empty discussion. A group founded before discussions existed has none, and an invalidated
     * discussion does not count either; reading creates nothing.
     */
    @Test
    void missingAndEmptyDiscussionAreDistinguishable() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long empty = createGroup(owner, "PRIVATE");
            long withoutDiscussion = createGroup(owner, "PRIVATE");
            long invalidated = createGroup(owner, "PRIVATE");
            data.thread(data.discussionOfGroup(invalidated), ownerId, "Hidden", CREATED);
            jdbcTemplate.update("DELETE FROM T_DISCUSSION WHERE GROUP_ID = ?", withoutDiscussion);
            jdbcTemplate.update("UPDATE T_DISCUSSION SET VALID = FALSE WHERE GROUP_ID = ?", invalidated);
            long before = count("SELECT COUNT(*) FROM T_DISCUSSION");

            JsonNode emptyBody = ok(owner, path(empty));
            assertThat(emptyBody.get("discussionId").asLong()).isEqualTo(data.discussionOfGroup(empty));
            assertThat(emptyBody.get("threads").get("content")).isEmpty();

            for (long groupId : new long[]{withoutDiscussion, invalidated})
            {
                JsonNode missing = ok(owner, path(groupId));
                assertThat(missing.get("groupId").asLong()).isEqualTo(groupId);
                assertThat(missing.has("discussionId")).isTrue();
                assertThat(missing.get("discussionId").isNull()).isTrue();
                assertThat(missing.get("threads").get("content")).isEmpty();
                assertThat(missing.get("threads").get("totalElements").asLong()).isZero();
            }
            assertThat(count("SELECT COUNT(*) FROM T_DISCUSSION")).isEqualTo(before);
        }
    }

    @Test
    void threadsArePaged() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long discussionId = data.discussionOfGroup(groupId);
            long first = data.thread(discussionId, ownerId, "First", CREATED);
            long second = data.thread(discussionId, ownerId, "Second", CREATED.plusMinutes(1));
            long third = data.thread(discussionId, ownerId, "Third", CREATED.plusMinutes(2));

            JsonNode page = ok(owner, path(groupId) + "?size=2");
            assertThat(threadIds(page)).containsExactly(third, second);
            assertThat(page.get("threads").get("page").asInt()).isZero();
            assertThat(page.get("threads").get("size").asInt()).isEqualTo(2);
            assertThat(page.get("threads").get("totalElements").asLong()).isEqualTo(3);
            assertThat(page.get("threads").get("totalPages").asInt()).isEqualTo(2);
            assertThat(threadIds(ok(owner, path(groupId) + "?page=1&size=2"))).containsExactly(first);
        }
    }

    /**
     * Visibility of a public group does not open its discussion and membership in another group, even as its owner,
     * gives no right here.
     */
    @Test
    void nonMembersCannotRead() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient stranger = HttpTestSupport.newClient();
             HttpClient anonymous = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long publicGroup = createGroup(owner, "PUBLIC");
            long privateGroup = createGroup(owner, "PRIVATE");
            data.thread(data.discussionOfGroup(publicGroup), ownerId, "Secret", CREATED);
            data.thread(data.discussionOfGroup(privateGroup), ownerId, "Secret", CREATED);
            register(stranger, "stranger");
            ok(stranger, path(createGroup(stranger, "PUBLIC")));

            assertProblem(http.get(stranger, path(publicGroup)), 403, "Operation not allowed", READING_DENIED);
            assertProblem(http.get(stranger, path(privateGroup)), 404, "Group not found", "Group not found.");
            assertProblem(http.get(stranger, path(Long.MAX_VALUE)), 404, "Group not found", "Group not found.");
            for (long groupId : new long[]{publicGroup, privateGroup})
            {
                assertThat(http.get(stranger, path(groupId)).body()).doesNotContain("Secret");
                assertThat(http.get(anonymous, path(groupId)).statusCode()).isEqualTo(401);
            }
        }
    }

    /**
     * The right is checked for every request: the same signed-in client loses it when the membership changes. Being
     * the author of an event of the group does not replace the membership.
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
                data.event(groupId, memberId, "Training");
                ok(member, path(groupId));
            }

            data.endMembership(publicGroup, memberId);
            data.endMembership(privateGroup, memberId);
            jdbcTemplate.update("UPDATE T_GROUP_MEMBERSHIP SET VALID = FALSE WHERE GROUP_ID = ? AND USER_ID = ?",
                    invalidMembershipGroup, memberId);

            assertProblem(http.get(member, path(publicGroup)), 403, "Operation not allowed", READING_DENIED);
            assertProblem(http.get(member, path(privateGroup)), 404, "Group not found", "Group not found.");
            assertProblem(http.get(member, path(invalidMembershipGroup)), 403, "Operation not allowed",
                    READING_DENIED);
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

            // The security filter rejects a blocked session before the controller and writes its own detail.
            HttpResponse<String> response = http.get(owner, path(groupId));

            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(http.json(response).get("title").asString()).isEqualTo("User account not active");
        }
    }

    /**
     * An invalidated group is closed even to its owner. Its threads are kept, and when the group is valid again, the
     * right depends on the membership at that moment.
     */
    @Test
    void invalidGroupIsClosedUntilItIsValidAgain() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long memberId = data.userId(register(member, "member"));
            long groupId = createGroup(owner, "PRIVATE");
            data.addMembership(groupId, memberId, "MEMBER");
            long threadId = data.thread(data.discussionOfGroup(groupId), ownerId, "Thread", CREATED);
            ok(member, path(groupId));

            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", groupId);

            assertProblem(http.get(owner, path(groupId)), 404, "Group not found", "Group not found.");
            assertProblem(http.get(member, path(groupId)), 404, "Group not found", "Group not found.");

            data.endMembership(groupId, memberId);
            jdbcTemplate.update("UPDATE T_GROUP SET VALID = TRUE WHERE ID = ?", groupId);

            assertThat(threadIds(ok(owner, path(groupId)))).containsExactly(threadId);
            assertProblem(http.get(member, path(groupId)), 404, "Group not found", "Group not found.");
        }
    }

    /**
     * The event has the same number as its group, so mixing the two identifiers up would show a wrong discussion.
     */
    @Test
    void discussionsOfOtherContextsStaySeparate() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long otherGroupId = createGroup(owner, "PRIVATE");
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = data.event(groupId, ownerId, "Training");
            while (groupId != eventId)
            {
                if (groupId < eventId)
                {
                    groupId = createGroup(owner, "PRIVATE");
                }
                else
                {
                    eventId = data.event(groupId, ownerId, "Training");
                }
            }
            jdbcTemplate.update("UPDATE T_EVENT SET GROUP_ID = ? WHERE ID = ?", groupId, eventId);
            long groupThread = data.thread(data.discussionOfGroup(groupId), ownerId, "Group", CREATED);
            long eventThread = data.thread(data.eventDiscussion(eventId, ownerId), ownerId, "Event", CREATED);
            long otherThread = data.thread(data.discussionOfGroup(otherGroupId), ownerId, "Other group", CREATED);

            assertThat(threadIds(ok(owner, path(groupId)))).containsExactly(groupThread);
            assertThat(threadIds(ok(owner, path(otherGroupId)))).containsExactly(otherThread);
            assertThat(threadIds(ok(owner, "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion")))
                    .containsExactly(eventThread);
        }
    }

    @Test
    void invalidThreadsAreHidden() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long discussionId = data.discussionOfGroup(groupId);
            long visible = data.thread(discussionId, ownerId, "Visible", CREATED);
            long hidden = data.thread(discussionId, ownerId, "Hidden", CREATED);
            jdbcTemplate.update("UPDATE T_DISCUSSION_THREAD SET VALID = FALSE WHERE ID = ?", hidden);

            JsonNode body = ok(owner, path(groupId));

            assertThat(threadIds(body)).containsExactly(visible);
            assertThat(body.get("threads").get("totalElements").asLong()).isEqualTo(1);
        }
    }

    @Test
    void malformedRequestsAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            register(owner, "owner");
            long groupId = createGroup(owner, "PRIVATE");

            for (String groupValue : List.of("abc", "99999999999999999999"))
            {
                assertProblem(http.get(owner, "/api/v1/groups/" + groupValue + "/discussion"), 400,
                        "Invalid discussion request", "Identifiers must be numbers.");
            }
            assertProblem(http.get(owner, path(groupId) + "?page=x"), 400, "Invalid discussion request",
                    "Paging parameters must be numbers.");
            assertProblem(http.get(owner, path(groupId) + "?page=-1"), 400, "Invalid discussion request",
                    "Page must not be negative.");
            for (String query : List.of("?size=0", "?size=101"))
            {
                assertProblem(http.get(owner, path(groupId) + query), 400, "Invalid discussion request",
                        "Page size must be between 1 and 100.");
            }
        }
    }

    /**
     * Only H2 lets a second valid discussion of the group be stored; PostgreSQL refuses it.
     */
    @Test
    void duplicateValidDiscussionsFailWithoutDetails() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            data.thread(data.discussionOfGroup(groupId), ownerId, "Secret one", CREATED);
            data.thread(data.groupDiscussion(groupId, ownerId), ownerId, "Secret two", CREATED);

            HttpResponse<String> response = http.get(owner, path(groupId));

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
            data.thread(data.discussionOfGroup(groupId), ownerId, "Thread", CREATED);
            List<Long> before = state(groupId);

            ok(owner, path(groupId));

            assertThat(state(groupId)).isEqualTo(before);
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

    private static String path(long groupId)
    {
        return "/api/v1/groups/" + groupId + "/discussion";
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
                count("SELECT SUM(VERSION) FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = " + groupId),
                count("SELECT SUM(VERSION) FROM T_DISCUSSION WHERE GROUP_ID = " + groupId),
                count("SELECT COUNT(*) FROM T_DISCUSSION"),
                count("SELECT COUNT(*) FROM T_DISCUSSION_THREAD"),
                count("SELECT SUM(VERSION) FROM T_DISCUSSION_THREAD"));
    }

    private long count(String sql)
    {
        Long value = jdbcTemplate.queryForObject(sql, Long.class);

        return value == null ? 0 : value;
    }
}
