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
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises attendance through authenticated HTTP requests and the real database mapping.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AttendanceHttpTest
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
    void recordsDecisionsAndReleasesCapacityWhenMembershipEnds() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient(); HttpClient member = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("attowner"));
            String login = HttpTestSupport.uniqueLogin("attmember");
            http.registerAndLogin(member, login);
            long groupId = http.json(http.send(owner, "POST", "/api/v1/groups",
                    "{\"name\":\"Attendance\",\"visibility\":\"PUBLIC\"}", http.csrf(owner))).get("id").asLong();
            String group = "/api/v1/groups/" + groupId;
            OffsetDateTime start = OffsetDateTime.now(ZoneOffset.UTC).plusDays(3);
            String request = "{\"title\":\"Training\",\"place\":\"Hall\",\"capacityLimit\":1,\"startsAt\":\"" + start
                    + "\",\"endsAt\":\"" + start.plusHours(1) + "\",\"registrationDeadline\":\"" + start.minusDays(1) + "\"}";
            var created = http.send(owner, "POST", group + "/events", request, http.csrf(owner));
            assertThat(created.statusCode()).isEqualTo(201);
            long eventId = http.json(created).get("id").asLong();
            String path = group + "/events/" + eventId + "/attendance";
            assertThat(http.send(member, "GET", path, null, null).statusCode()).isEqualTo(403);
            assertThat(http.send(owner, "POST", group + "/members", "{\"login\":\"" + login + "\"}", http.csrf(owner)).statusCode()).isEqualTo(201);
            assertThat(http.json(http.send(member, "GET", path, null, null)).get("totalGoing").asLong()).isZero();
            var first = http.send(member, "PUT", path + "/me", "{\"response\":\"GOING\"}", http.csrf(member));
            assertThat(first.statusCode()).isEqualTo(200);
            var repeated = http.send(member, "PUT", path + "/me", "{\"response\":\"GOING\"}", http.csrf(member));
            assertThat(repeated.statusCode()).isEqualTo(200);
            assertThat(http.json(repeated).get("respondedAt").asString()).isEqualTo(http.json(first).get("respondedAt").asString());
            assertThat(http.send(owner, "PUT", path + "/me", "{\"response\":\"GOING\"}", http.csrf(owner)).statusCode()).isEqualTo(409);
            assertThat(http.send(owner, "PUT", path + "/me", "{\"response\":\"NOT_GOING\"}", http.csrf(owner)).statusCode()).isEqualTo(200);
            var overview = http.json(http.send(owner, "GET", path, null, null));
            assertThat(overview.get("totalGoing").asLong()).isEqualTo(1);
            assertThat(overview.get("participants").size()).isEqualTo(1);
            long memberId = jdbc.queryForObject("SELECT ID FROM T_USER WHERE LOGIN = ?", Long.class, login);
            assertThat(http.send(owner, "DELETE", group + "/members/" + memberId, null, http.csrf(owner)).statusCode()).isEqualTo(200);
            assertThat(http.json(http.send(owner, "GET", path, null, null)).get("totalGoing").asLong()).isZero();
            assertThat(jdbc.queryForObject("SELECT VALID FROM T_ATTENDANCE WHERE EVENT_ID = ? AND USER_ID = ?", Boolean.class, eventId, memberId)).isFalse();
            assertThat(http.send(member, "GET", path, null, null).statusCode()).isEqualTo(403);
            assertThat(http.send(owner, "PUT", path + "/me", "{\"response\":\"GOING\"}", http.csrf(owner)).statusCode()).isEqualTo(200);
        }
    }
}
