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
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTTP integration coverage for adding a member to a group (US-04-04 "Přidat člena do skupiny").
 * Memberships of the owners are inserted directly where the test needs a specific role.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GroupMemberAddHttpTest
{
    private static final String GROUPS = "/api/v1/groups";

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

    /**
     * AC1, AC2, AC5, AC6, AC9, AC10: the owner adds a registered user by a messy login; the added user then sees
     * the group, the group version is raised by one, usable for a later PATCH, and the history records who added whom.
     */
    @Test
    void ownerAddsRegisteredUserWhoThenSeesTheGroup() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient target = HttpTestSupport.newClient())
        {
            String ownerLogin = HttpTestSupport.uniqueLogin("owner");
            http.registerAndLogin(owner, ownerLogin);
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            http.registerAndLogin(target, targetLogin);
            long groupId = createGroup(owner, "{\"name\":\"Florbal\",\"visibility\":\"PRIVATE\"}");
            long version = version(owner, groupId);
            long targetId = userId(targetLogin);

            HttpResponse<String> response = addMember(owner, groupId,
                    "{\"login\":\"  " + targetLogin.toUpperCase(Locale.ROOT) + " \"}");

            assertThat(response.statusCode()).isEqualTo(201);
            assertThat(response.headers().firstValue("Location")).isEmpty();
            JsonNode detail = http.json(response);
            assertThat(detail.get("myRole").asString()).isEqualTo("OWNER");
            assertThat(detail.get("version").asLong()).isEqualTo(version + 1);
            assertThat(detail.get("members")).anySatisfy(member ->
            {
                assertThat(member.get("userId").asLong()).isEqualTo(targetId);
                assertThat(member.get("displayName").asString()).isEqualTo("Sport Fan");
                assertThat(member.get("role").asString()).isEqualTo("MEMBER");
            });

            HttpResponse<String> seen = http.get(target, GROUPS + "/" + groupId);
            assertThat(seen.statusCode()).isEqualTo(200);
            assertThat(http.json(seen).get("myRole").asString()).isEqualTo("MEMBER");
            assertThat(version(owner, groupId)).isEqualTo(version + 1);
            assertThat(http.patch(owner, GROUPS + "/" + groupId,
                    "{\"name\":\"Florbal Poruba\",\"version\":" + (version + 1) + "}").statusCode()).isEqualTo(200);

            List<Map<String, Object>> history = jdbcTemplate.queryForList(
                    "SELECT ATTRIBUTE_NAME, OLD_VALUE, NEW_VALUE, CHANGED_BY, MEMBERSHIP_ID FROM T_GROUP_HISTORY "
                            + "WHERE GROUP_ID = ? AND MEMBER_USER_ID = ? ORDER BY ID", groupId, targetId);
            Long membershipId = jdbcTemplate.queryForObject(
                    "SELECT ID FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? AND USER_ID = ?", Long.class, groupId,
                    targetId);
            assertThat(history).extracting(row -> row.get("MEMBERSHIP_ID")).containsOnly(membershipId);
            assertThat(history).extracting(row -> row.get("ATTRIBUTE_NAME"))
                    .containsExactly("MEMBERSHIP_STATUS", "MEMBERSHIP_ROLE");
            assertThat(history).extracting(row -> row.get("OLD_VALUE")).containsOnlyNulls();
            assertThat(history).extracting(row -> row.get("NEW_VALUE")).containsExactly("ACTIVE", "MEMBER");
            assertThat(history).allSatisfy(row ->
                    assertThat(((Number) row.get("CHANGED_BY")).longValue()).isEqualTo(userId(ownerLogin)));
        }
    }

    @Test
    void secondaryOwnerMayAddMember() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient deputy = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long groupId = createGroup(owner, "{\"name\":\"Hokej\"}");
            String deputyLogin = HttpTestSupport.uniqueLogin("deputy");
            http.registerAndLogin(deputy, deputyLogin);
            addMembership(groupId, deputyLogin, "SECONDARY_OWNER");
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            registerUser(targetLogin);

            HttpResponse<String> response = addMember(deputy, groupId, "{\"login\":\"" + targetLogin + "\"}");

            assertThat(response.statusCode()).isEqualTo(201);
            assertThat(http.json(response).get("myRole").asString()).isEqualTo("SECONDARY_OWNER");
        }
    }

    /**
     * AC11: only owners may add; visibility of the group decides between 403 and 404 for outsiders.
     */
    @Test
    void onlyOwnersMayAddMembers() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient();
             HttpClient stranger = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long publicGroup = createGroup(owner, "{\"name\":\"Veřejná\",\"visibility\":\"PUBLIC\"}");
            long privateGroup = createGroup(owner, "{\"name\":\"Soukromá\",\"visibility\":\"PRIVATE\"}");
            String memberLogin = HttpTestSupport.uniqueLogin("member");
            http.registerAndLogin(member, memberLogin);
            addMembership(publicGroup, memberLogin, "MEMBER");
            http.registerAndLogin(stranger, HttpTestSupport.uniqueLogin("stranger"));
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            registerUser(targetLogin);
            String body = "{\"login\":\"" + targetLogin + "\"}";
            String unknownBody = "{\"login\":\"" + HttpTestSupport.uniqueLogin("nobody") + "\"}";

            for (HttpClient client : List.of(member, stranger))
            {
                for (String requestBody : List.of(body, unknownBody))
                {
                    HttpResponse<String> response = addMember(client, publicGroup, requestBody);
                    assertThat(response.statusCode()).isEqualTo(403);
                    assertThat(http.json(response).get("title").asString()).isEqualTo("Operation not allowed");
                }
            }
            HttpResponse<String> hidden = addMember(stranger, privateGroup, body);
            assertThat(hidden.statusCode()).isEqualTo(404);
            assertThat(http.json(hidden).get("title").asString()).isEqualTo("Group not found");
            assertThat(http.send(owner, "POST", GROUPS + "/" + publicGroup + "/members", body, null).statusCode())
                    .isEqualTo(403);

            assertThat(memberships(userId(targetLogin))).isZero();
        }
    }

    @Test
    void inactiveOwnerCannotAddMember() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            String ownerLogin = HttpTestSupport.uniqueLogin("owner");
            http.registerAndLogin(owner, ownerLogin);
            long groupId = createGroup(owner, "{\"name\":\"Judo\"}");
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            registerUser(targetLogin);
            jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE LOGIN = ?", ownerLogin);

            HttpResponse<String> response = addMember(owner, groupId, "{\"login\":\"" + targetLogin + "\"}");

            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(http.json(response).get("title").asString()).isEqualTo("User account not active");
            assertThat(memberships(userId(targetLogin))).isZero();
        }
    }

    /**
     * AC2: an unknown login and a blocked user are both reported as "User not found" without echoing the login.
     */
    @Test
    void unknownOrInactiveUserCannotBeAdded() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long groupId = createGroup(owner, "{\"name\":\"Box\"}");
            String unknownLogin = HttpTestSupport.uniqueLogin("nobody");
            String blockedLogin = HttpTestSupport.uniqueLogin("blocked");
            registerUser(blockedLogin);
            jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE LOGIN = ?", blockedLogin);

            for (String login : List.of(unknownLogin, blockedLogin))
            {
                HttpResponse<String> response = addMember(owner, groupId, "{\"login\":\"" + login + "\"}");

                assertThat(response.statusCode()).isEqualTo(404);
                assertThat(http.json(response).get("title").asString()).isEqualTo("User not found");
                assertThat(response.body()).doesNotContain(login);
            }
            assertThat(memberships(userId(blockedLogin))).isZero();
        }
    }

    /**
     * AC4, AC7: a user cannot be added twice, including the owner adding themselves.
     */
    @Test
    void activeMemberCannotBeAddedTwice() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            String ownerLogin = HttpTestSupport.uniqueLogin("owner");
            http.registerAndLogin(owner, ownerLogin);
            long groupId = createGroup(owner, "{\"name\":\"Squash\"}");
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            registerUser(targetLogin);
            String body = "{\"login\":\"" + targetLogin + "\"}";

            assertThat(addMember(owner, groupId, body).statusCode()).isEqualTo(201);
            HttpResponse<String> second = addMember(owner, groupId, body);
            assertThat(second.statusCode()).isEqualTo(409);
            assertThat(http.json(second).get("title").asString()).isEqualTo("Already a member");
            assertThat(addMember(owner, groupId, "{\"login\":\"" + ownerLogin + "\"}").statusCode())
                    .isEqualTo(409);

            assertThat(memberships(userId(targetLogin))).isEqualTo(1);
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? "
                    + "AND USER_ID = ? AND STATUS = 'ACTIVE'", Integer.class, groupId, userId(targetLogin)))
                    .isEqualTo(1);
        }
    }

    /**
     * AC8: a user whose membership ended may be added again; the old row is kept.
     */
    @Test
    void formerMemberMayJoinAgain() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long groupId = createGroup(owner, "{\"name\":\"Plavání\"}");
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            registerUser(targetLogin);
            long targetId = userId(targetLogin);
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
            jdbcTemplate.update("INSERT INTO T_GROUP_MEMBERSHIP (GROUP_ID, USER_ID, ROLE, STATUS, CREATED_AT, "
                            + "ENDED_AT, CREATED_BY_OBJECT_ID, CREATED_BY_OBJECT_TYPE, VERSION) "
                            + "VALUES (?, ?, 'MEMBER', 'ENDED', ?, ?, ?, 'USER', 0)",
                    groupId, targetId, now.minusDays(1), now.minusHours(1), targetId);

            HttpResponse<String> response = addMember(owner, groupId, "{\"login\":\"" + targetLogin + "\"}");

            assertThat(response.statusCode()).isEqualTo(201);
            assertThat(memberships(targetId)).isEqualTo(2);
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE USER_ID = ? "
                    + "AND STATUS = 'ACTIVE'", Integer.class, targetId)).isEqualTo(1);
        }
    }

    /**
     * AC3: an invalidated group is hidden; malformed requests are rejected with Problem Details.
     */
    @Test
    void invalidGroupAndInvalidRequestsAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long groupId = createGroup(owner, "{\"name\":\"Šachy\"}");
            long invalidGroup = createGroup(owner, "{\"name\":\"Zrušená\"}");
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            registerUser(targetLogin);
            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", invalidGroup);

            HttpResponse<String> gone = addMember(owner, invalidGroup, "{\"login\":\"" + targetLogin + "\"}");
            assertThat(gone.statusCode()).isEqualTo(404);
            assertThat(http.json(gone).get("title").asString()).isEqualTo("Group not found");

            for (String body : List.of("{}", "{\"login\":\"   \"}", "{\"login\":\"x\",\"role\":\"OWNER\"}",
                    "{\"login\":"))
            {
                HttpResponse<String> response = addMember(owner, groupId, body);
                assertThat(response.statusCode()).isEqualTo(400);
                assertThat(http.json(response).get("title").asString()).isEqualTo("Invalid group data");
            }
            assertThat(http.send(owner, "POST", GROUPS + "/abc/members", "{\"login\":\"x\"}",
                    http.csrf(owner)).statusCode()).isEqualTo(400);
            assertThat(memberships(userId(targetLogin))).isZero();
        }
    }

    /**
     * Registers a user who only needs to exist (never logs in); the throwaway client is closed afterwards.
     */
    private void registerUser(String login) throws Exception
    {
        try (HttpClient client = HttpTestSupport.newClient())
        {
            http.register(client, login, HttpTestSupport.DEFAULT_PASSWORD);
        }
    }

    private HttpResponse<String> addMember(HttpClient client, long groupId, String body) throws Exception
    {
        return http.send(client, "POST", GROUPS + "/" + groupId + "/members", body, http.csrf(client));
    }

    private long createGroup(HttpClient client, String body) throws Exception
    {
        HttpResponse<String> response = http.send(client, "POST", GROUPS, body, http.csrf(client));
        assertThat(response.statusCode()).isEqualTo(201);

        return http.json(response).get("id").asLong();
    }

    private long version(HttpClient client, long groupId) throws Exception
    {
        return http.json(http.get(client, GROUPS + "/" + groupId)).get("version").asLong();
    }

    private long userId(String login)
    {
        Long id = jdbcTemplate.queryForObject("SELECT ID FROM T_USER WHERE LOGIN = ?", Long.class, login);
        assertThat(id).isNotNull();

        return id;
    }

    private int memberships(long userId)
    {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE USER_ID = ?",
                Integer.class, userId);
        assertThat(count).isNotNull();

        return count;
    }

    private void addMembership(long groupId, String login, String role)
    {
        long userId = userId(login);
        jdbcTemplate.update("INSERT INTO T_GROUP_MEMBERSHIP (GROUP_ID, USER_ID, ROLE, STATUS, CREATED_AT, "
                        + "CREATED_BY_OBJECT_ID, CREATED_BY_OBJECT_TYPE, VERSION) VALUES (?, ?, ?, 'ACTIVE', ?, ?, 'USER', 0)",
                groupId, userId, role, OffsetDateTime.now(ZoneOffset.UTC).minusDays(1), userId);
    }
}
