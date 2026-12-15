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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTTP integration coverage for listing the signed-in user's groups (US-04-02 AC11 "Moje skupiny").
 * The H2 database is shared by all test classes, so every assertion only concerns data created by the test itself.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class MyGroupsHttpTest
{
    private static final String GROUPS = "/api/v1/groups";
    private static final String MY_GROUPS = "/api/v1/users/me/groups";
    private static final String PROBLEM_JSON = "application/problem+json";

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper mapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private HttpTestSupport http;

    @BeforeEach
    void setUp()
    {
        http = new HttpTestSupport(port, mapper);
    }

    @Test
    void listsOnlyActiveMembershipsOfValidGroupsWithRoles() throws Exception
    {
        try (HttpClient me = HttpTestSupport.newClient();
             HttpClient other = HttpTestSupport.newClient())
        {
            String myLogin = HttpTestSupport.uniqueLogin("me");
            http.registerAndLogin(me, myLogin);
            http.registerAndLogin(other, HttpTestSupport.uniqueLogin("other"));
            long myId = userId(myLogin);

            createGroup(me, "Běh");
            createGroup(me, "Atletika");
            long cycling = createGroup(other, "Cyklistika");
            addMember(other, cycling, myLogin);
            long swimming = createGroup(other, "Plavání");
            addMember(other, swimming, myLogin);
            jdbcTemplate.update("UPDATE T_GROUP_MEMBERSHIP SET STATUS = 'ENDED', ENDED_AT = CREATED_AT "
                    + "WHERE GROUP_ID = ? AND USER_ID = ?", swimming, myId);
            long tennis = createGroup(other, "Tenis");
            addMember(other, tennis, myLogin);
            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", tennis);
            createGroup(other, "Golf");

            HttpResponse<String> response = http.get(me, MY_GROUPS);

            assertThat(response.statusCode()).isEqualTo(200);
            JsonNode page = http.json(response);
            JsonNode content = page.get("content");
            assertThat(content).hasSize(3);
            assertThat(content.get(0).get("name").asString()).isEqualTo("Atletika");
            assertThat(content.get(0).get("myRole").asString()).isEqualTo("OWNER");
            assertThat(content.get(1).get("name").asString()).isEqualTo("Běh");
            assertThat(content.get(1).get("myRole").asString()).isEqualTo("OWNER");
            assertThat(content.get(2).get("name").asString()).isEqualTo("Cyklistika");
            assertThat(content.get(2).get("myRole").asString()).isEqualTo("MEMBER");
            assertThat(content).allSatisfy(item -> assertThat(item.get("visibility").asString()).isEqualTo("PRIVATE"));
            assertThat(page.get("totalElements").asLong()).isEqualTo(3);
            assertThat(page.get("page").asInt()).isZero();
            assertThat(page.get("size").asInt()).isEqualTo(20);
            assertThat(page.get("totalPages").asInt()).isEqualTo(1);

            long firstId = content.get(0).get("id").asLong();
            assertThat(http.get(me, GROUPS + "/" + firstId).statusCode()).isEqualTo(200);
        }
    }

    @Test
    void pagesAreStableAndComplete() throws Exception
    {
        try (HttpClient me = HttpTestSupport.newClient())
        {
            http.registerAndLogin(me, HttpTestSupport.uniqueLogin("me"));
            long football1 = createGroup(me, "Fotbal");
            long football2 = createGroup(me, "Fotbal");
            long basketball = createGroup(me, "Basketbal");

            List<Long> ids = new ArrayList<>();
            for (int page = 0; page < 3; page++)
            {
                JsonNode body = http.json(http.get(me, MY_GROUPS + "?page=" + page + "&size=1"));
                assertThat(body.get("totalPages").asInt()).isEqualTo(3);
                assertThat(body.get("totalElements").asLong()).isEqualTo(3);
                assertThat(body.get("content")).hasSize(1);
                ids.add(body.get("content").get(0).get("id").asLong());
            }
            assertThat(ids).containsExactly(basketball, Math.min(football1, football2),
                    Math.max(football1, football2));

            HttpResponse<String> beyond = http.get(me, MY_GROUPS + "?page=5&size=1");
            assertThat(beyond.statusCode()).isEqualTo(200);
            JsonNode body = http.json(beyond);
            assertThat(body.get("content")).isEmpty();
            assertThat(body.get("totalElements").asLong()).isEqualTo(3);
        }
    }

    @Test
    void userWithoutGroupsGetsEmptyPage() throws Exception
    {
        try (HttpClient me = HttpTestSupport.newClient())
        {
            http.registerAndLogin(me, HttpTestSupport.uniqueLogin("me"));

            HttpResponse<String> response = http.get(me, MY_GROUPS);

            assertThat(response.statusCode()).isEqualTo(200);
            JsonNode body = http.json(response);
            assertThat(body.get("content")).isEmpty();
            assertThat(body.get("totalElements").asLong()).isZero();
        }
    }

    @Test
    void invalidPagingIsRejected() throws Exception
    {
        try (HttpClient me = HttpTestSupport.newClient())
        {
            http.registerAndLogin(me, HttpTestSupport.uniqueLogin("me"));
            // A user with a group, otherwise the facade returns the empty page before the offset is computed.
            createGroup(me, "Běh");

            for (String query : List.of("?page=-1", "?size=0", "?size=101", "?page=2147483647&size=100"))
            {
                HttpResponse<String> response = http.get(me, MY_GROUPS + query);
                assertThat(response.statusCode()).as(query).isEqualTo(400);
                assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                        type -> assertThat(type).startsWith(PROBLEM_JSON));
            }
            HttpResponse<String> notNumber = http.get(me, MY_GROUPS + "?page=abc");
            assertThat(notNumber.statusCode()).isEqualTo(400);
            assertThat(notNumber.headers().firstValue("Content-Type")).hasValueSatisfying(
                    type -> assertThat(type).startsWith(PROBLEM_JSON));
            assertThat(http.json(notNumber).get("detail").asString()).isEqualTo("Paging parameters must be numbers.");
        }
    }

    @Test
    void requiresActiveSignedInUser() throws Exception
    {
        try (HttpClient anonymous = HttpTestSupport.newClient();
             HttpClient blocked = HttpTestSupport.newClient())
        {
            assertThat(http.get(anonymous, MY_GROUPS).statusCode()).isEqualTo(401);

            String login = HttpTestSupport.uniqueLogin("blocked");
            http.registerAndLogin(blocked, login);
            jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE LOGIN = ?", login);

            HttpResponse<String> response = http.get(blocked, MY_GROUPS);
            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(http.json(response).get("title").asString()).isEqualTo("User account not active");
        }
    }

    private long createGroup(HttpClient client, String name) throws Exception
    {
        HttpResponse<String> response = http.send(client, "POST", GROUPS,
                "{\"name\":\"" + name + "\",\"visibility\":\"PRIVATE\"}", http.csrf(client));
        assertThat(response.statusCode()).isEqualTo(201);

        return http.json(response).get("id").asLong();
    }

    private void addMember(HttpClient client, long groupId, String login) throws Exception
    {
        HttpResponse<String> response = http.send(client, "POST", GROUPS + "/" + groupId + "/members",
                "{\"login\":\"" + login + "\"}", http.csrf(client));
        assertThat(response.statusCode()).isEqualTo(201);
    }

    private long userId(String login)
    {
        Long id = jdbcTemplate.queryForObject("SELECT ID FROM T_USER WHERE LOGIN = ?", Long.class, login);
        assertThat(id).isNotNull();

        return id;
    }
}
