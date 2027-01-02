package cz.osu.sportmeet;

import cz.osu.sportmeet.support.HttpTestSupport;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises event detail through authenticated HTTP requests and the real database mapping.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class EventDetailHttpTest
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
    void listsEventsOnlyForCurrentMembers() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient(); HttpClient stranger = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("listowner"));
            String login = HttpTestSupport.uniqueLogin("listreader");
            http.registerAndLogin(stranger, login);
            long groupId = http.json(http.send(owner, "POST", "/api/v1/groups",
                    "{\"name\":\"List group\",\"visibility\":\"PUBLIC\"}", http.csrf(owner))).get("id").asLong();
            var created = createEvent(owner, groupId, validRequest());
            assertThat(created.statusCode()).isEqualTo(201);
            long eventId = http.json(created).get("id").asLong();
            String path = "/api/v1/groups/" + groupId + "/events";
            String mine = "/api/v1/users/me/events";
            var page = http.json(http.send(owner, "GET", path + "?size=1&attendance=UNANSWERED", null, null));
            assertThat(page.get("totalElements").asLong()).isEqualTo(1);
            assertThat(page.get("content").get(0).get("id").asLong()).isEqualTo(eventId);
            assertThat(page.get("content").get(0).get("totalGoing").asLong()).isZero();
            assertThat(http.json(http.send(owner, "GET", mine, null, null)).get("totalElements").asLong()).isEqualTo(1);
            assertThat(http.send(stranger, "GET", path, null, null).statusCode()).isEqualTo(403);
            assertThat(http.json(http.send(stranger, "GET", mine, null, null)).get("totalElements").asLong()).isZero();
            assertThat(http.send(owner, "GET", mine + "?size=101", null, null).statusCode()).isEqualTo(400);
            assertThat(http.json(http.send(owner, "GET", mine + "?attendance=GOING", null, null)).get("totalElements").asLong()).isZero();
            assertThat(http.send(owner, "POST", "/api/v1/groups/" + groupId + "/members",
                    "{\"login\":\"" + login + "\"}", http.csrf(owner)).statusCode()).isEqualTo(201);
            assertThat(http.json(http.send(stranger, "GET", mine, null, null)).get("totalElements").asLong()).isEqualTo(1);
            jdbc.update("UPDATE T_EVENT SET VALID = FALSE WHERE ID = ?", eventId);
            assertThat(http.json(http.send(owner, "GET", mine, null, null)).get("totalElements").asLong()).isZero();
        }
    }

    @Test
    void readsStoredStatesAndRejectsUnavailableEvents() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient(); HttpClient stranger = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("eventowner"));
            long groupId = http.json(http.send(owner, "POST", "/api/v1/groups",
                    "{\"name\":\"Florbal\",\"visibility\":\"PUBLIC\"}", http.csrf(owner))).get("id").asLong();
            HttpResponse<String> created = createEvent(owner, groupId, validRequest());
            assertThat(created.statusCode()).isEqualTo(201);
            long eventId = http.json(created).get("id").asLong();
            long authorId = http.json(created).get("authorId").asLong();
            String path = "/api/v1/groups/" + groupId + "/events/" + eventId;
            var before = jdbc.queryForMap("SELECT * FROM T_EVENT WHERE ID = ?", eventId);
            var groupBefore = jdbc.queryForMap("SELECT * FROM T_GROUP WHERE ID = ?", groupId);
            var response = http.send(owner, "GET", path, null, null);
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
            var detail = http.json(response);
            assertThat(detail.get("author").get("userId").asLong()).isEqualTo(authorId);
            assertThat(detail.get("author").get("displayName").asString()).isEqualTo("Sport Fan");
            assertThat(detail.get("description").isNull()).isTrue();
            assertThat(detail.get("capacityLimit").isNull()).isTrue();
            assertThat(detail.get("status").asString()).isEqualTo("PLANNED");
            assertThat(detail.has("participants")).isFalse();
            assertThat(detail.has("participantCount")).isFalse();
            assertThat(jdbc.queryForMap("SELECT * FROM T_EVENT WHERE ID = ?", eventId)).isEqualTo(before);
            assertThat(jdbc.queryForMap("SELECT * FROM T_GROUP WHERE ID = ?", groupId)).isEqualTo(groupBefore);
            assertThat(http.send(stranger, "GET", path, null, null).statusCode()).isEqualTo(401);
            String login = HttpTestSupport.uniqueLogin("reader");
            http.registerAndLogin(stranger, login);
            assertThat(http.send(stranger, "GET", path, null, null).statusCode()).isEqualTo(403);
            assertThat(http.send(owner, "POST", "/api/v1/groups/" + groupId + "/members",
                    "{\"login\":\"" + login + "\"}", http.csrf(owner)).statusCode()).isEqualTo(201);
            assertThat(http.send(stranger, "GET", path, null, null).statusCode()).isEqualTo(200);
            long readerId = jdbc.queryForObject("SELECT ID FROM T_USER WHERE LOGIN = ?", Long.class, login);
            jdbc.update("UPDATE T_GROUP_MEMBERSHIP SET ROLE = 'SECONDARY_OWNER' WHERE GROUP_ID = ? AND USER_ID = ?", groupId, readerId);
            assertThat(http.send(stranger, "GET", path, null, null).statusCode()).isEqualTo(200);
            jdbc.update("UPDATE T_GROUP_MEMBERSHIP SET ROLE = 'MEMBER' WHERE GROUP_ID = ? AND USER_ID = ?", groupId, readerId);
            assertThat(http.send(owner, "DELETE", "/api/v1/groups/" + groupId + "/members/" + readerId,
                    null, http.csrf(owner)).statusCode()).isEqualTo(200);
            assertThat(http.send(stranger, "GET", path, null, null).statusCode()).isEqualTo(403);
            jdbc.update("UPDATE T_EVENT SET STATUS = 'CANCELLED', CANCELLED_AT = CURRENT_TIMESTAMP WHERE ID = ?", eventId);
            assertThat(http.json(http.send(owner, "GET", path, null, null)).get("status").asString()).isEqualTo("CANCELLED");
            jdbc.update("UPDATE T_EVENT SET STATUS = 'COMPLETED', CANCELLED_AT = NULL, COMPLETED_AT = CURRENT_TIMESTAMP WHERE ID = ?", eventId);
            assertThat(http.json(http.send(owner, "GET", path, null, null)).get("status").asString()).isEqualTo("COMPLETED");
            long otherGroup = http.json(http.send(owner, "POST", "/api/v1/groups",
                    "{\"name\":\"Other\"}", http.csrf(owner))).get("id").asLong();
            assertThat(http.send(owner, "GET", "/api/v1/groups/" + otherGroup + "/events/" + eventId, null, null).statusCode()).isEqualTo(404);
            jdbc.update("UPDATE T_EVENT SET VALID = FALSE WHERE ID = ?", eventId);
            assertThat(http.send(owner, "GET", path, null, null).statusCode()).isEqualTo(404);
        }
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
