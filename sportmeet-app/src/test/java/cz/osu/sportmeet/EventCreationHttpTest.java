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
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises event creation through authenticated HTTP requests and the real database mapping.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class EventCreationHttpTest
{
    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper mapper;

    @Autowired
    private JdbcTemplate jdbc;

    private HttpTestSupport http;

    @BeforeEach
    void setUp()
    {
        http = new HttpTestSupport(port, mapper);
    }

    @Test
    void ownerCreatesEventWithoutAutomaticAttendance() throws Exception
    {
        try (HttpClient client = HttpTestSupport.newClient())
        {
            http.registerAndLogin(client, HttpTestSupport.uniqueLogin("eventowner"));
            long groupId = http.json(http.send(client, "POST", "/api/v1/groups",
                    "{\"name\":\"Florbal\"}", http.csrf(client))).get("id").asLong();
            HttpResponse<String> response = createEvent(client, groupId, validRequest());
            assertThat(response.statusCode()).isEqualTo(201);
            long id = http.json(response).get("id").asLong();
            assertThat(response.headers().firstValue("Location"))
                    .contains("/api/v1/groups/" + groupId + "/events/" + id);
            assertThat(http.json(response).get("status").asString()).isEqualTo("PLANNED");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM T_EVENT WHERE ID = ?", Integer.class, id))
                    .isEqualTo(1);
        }
    }

    @Test
    void newEventHasExactlyOneEmptyDiscussion() throws Exception
    {
        try (HttpClient client = HttpTestSupport.newClient())
        {
            String login = HttpTestSupport.uniqueLogin("eventowner");
            http.registerAndLogin(client, login);
            long groupId = http.json(http.send(client, "POST", "/api/v1/groups",
                    "{\"name\":\"Basketball\"}", http.csrf(client))).get("id").asLong();
            HttpResponse<String> created = createEvent(client, groupId, validRequest());
            assertThat(created.statusCode()).isEqualTo(201);
            long eventId = http.json(created).get("id").asLong();

            Map<String, Object> discussion = jdbc.queryForMap(
                    "SELECT ID, VALID, GROUP_ID, CREATED_BY_OBJECT_ID FROM T_DISCUSSION WHERE EVENT_ID = ?", eventId);
            assertThat(discussion.get("VALID")).isEqualTo(true);
            assertThat(discussion.get("GROUP_ID")).isNull();
            assertThat(discussion.get("CREATED_BY_OBJECT_ID"))
                    .isEqualTo(new DiscussionTestData(jdbc).userId(login));

            HttpResponse<String> response = http.get(client,
                    "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion");

            assertThat(response.statusCode()).isEqualTo(200);
            JsonNode body = http.json(response);
            assertThat(body.get("discussionId").asLong()).isEqualTo(((Number) discussion.get("ID")).longValue());
            assertThat(body.get("threads").get("content").isEmpty()).isTrue();
        }
    }

    @Test
    void rejectsPastStartAndExpiredDeadline() throws Exception
    {
        try (HttpClient client = HttpTestSupport.newClient())
        {
            http.registerAndLogin(client, HttpTestSupport.uniqueLogin("eventowner"));
            long groupId = http.json(http.send(client, "POST", "/api/v1/groups",
                    "{\"name\":\"Volleyball\"}", http.csrf(client))).get("id").asLong();
            OffsetDateTime yesterday = OffsetDateTime.now(ZoneOffset.UTC).minusDays(1);
            int discussionsBefore = discussionCount();
            String payload = request(yesterday, yesterday.plusHours(2), yesterday.minusHours(1));
            assertThat(createEvent(client, groupId, payload).statusCode()).isEqualTo(400);
            assertThat(discussionCount()).isEqualTo(discussionsBefore);
        }
    }

    @Test
    void nonMemberCannotCreateEventInPrivateGroup() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient(); HttpClient stranger = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("eventowner"));
            long groupId = http.json(http.send(owner, "POST", "/api/v1/groups",
                    "{\"name\":\"Private club\"}", http.csrf(owner))).get("id").asLong();
            http.registerAndLogin(stranger, HttpTestSupport.uniqueLogin("outsider"));
            assertThat(createEvent(stranger, groupId, validRequest()).statusCode()).isEqualTo(404);
        }
    }

    private int discussionCount()
    {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM T_DISCUSSION", Integer.class);
        assertThat(count).isNotNull();

        return count;
    }

    private HttpResponse<String> createEvent(HttpClient client, long groupId, String json) throws Exception
    {
        return http.send(client, "POST", "/api/v1/groups/" + groupId + "/events", json, http.csrf(client));
    }

    private static String validRequest()
    {
        OffsetDateTime start = OffsetDateTime.now(ZoneOffset.UTC).plusDays(3);

        return request(start, start.plusHours(2), start.minusDays(1));
    }

    private static String request(OffsetDateTime start, OffsetDateTime end, OffsetDateTime deadline)
    {
        return "{\"title\":\"Florbal\",\"place\":\"Sport hall\",\"startsAt\":\"" + start +
                "\",\"endsAt\":\"" + end + "\",\"registrationDeadline\":\"" + deadline + "\"}";
    }
}
