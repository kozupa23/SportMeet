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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTTP integration coverage for changing a group (KAN-19, US-04-03 "Upravit údaje sportovní skupiny").
 * Members other than the founder are inserted directly, because adding members has no endpoint yet.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GroupUpdateHttpTest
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
     * AC1, AC2, AC5, AC7: the owner changes name, description and visibility; the new data is returned and
     * stays available, and every change is recorded in the history with time and originator.
     */
    @Test
    void ownerChangesGroupAndChangesAreRecordedInHistory() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            String ownerLogin = HttpTestSupport.uniqueLogin("owner");
            http.registerAndLogin(owner, ownerLogin);
            long groupId = createGroup(owner, "{\"name\":\"Florbal\",\"description\":\"Úterý\"}");
            long version = version(owner, groupId);

            HttpResponse<String> response = http.patch(owner, GROUPS + "/" + groupId,
                    "{\"name\":\" Florbal Ostrava \",\"description\":\"\",\"visibility\":\"PUBLIC\","
                            + "\"version\":" + version + "}");

            assertThat(response.statusCode()).isEqualTo(200);
            JsonNode changed = http.json(response);
            assertThat(changed.get("name").asString()).isEqualTo("Florbal Ostrava");
            assertThat(changed.get("description").isNull()).isTrue();
            assertThat(changed.get("visibility").asString()).isEqualTo("PUBLIC");
            assertThat(changed.get("version").asLong()).isGreaterThan(version);

            JsonNode reloaded = http.json(http.get(owner, GROUPS + "/" + groupId));
            assertThat(reloaded.get("name").asString()).isEqualTo("Florbal Ostrava");
            assertThat(reloaded.get("description").isNull()).isTrue();
            assertThat(reloaded.get("visibility").asString()).isEqualTo("PUBLIC");

            List<Map<String, Object>> history = history(groupId);
            assertThat(history).extracting(row -> row.get("ATTRIBUTE_NAME"))
                    .containsExactly("NAME", "DESCRIPTION", "VISIBILITY");
            assertThat(history).extracting(row -> row.get("OLD_VALUE"))
                    .containsExactly("Florbal", "Úterý", "PRIVATE");
            assertThat(history).extracting(row -> row.get("NEW_VALUE"))
                    .containsExactly("Florbal Ostrava", null, "PUBLIC");
            assertThat(history).allSatisfy(row ->
            {
                assertThat(((Number) row.get("CHANGED_BY")).longValue()).isEqualTo(userId(ownerLogin));
                assertThat(row.get("CHANGED_BY_TYPE")).isEqualTo("USER");
                assertThat(row.get("CHANGED_AT")).isNotNull();
                assertThat(row.get("MEMBER_USER_ID")).isNull();
            });
        }
    }

    /**
     * Omitted attributes stay unchanged; sending the current values changes nothing and records nothing.
     */
    @Test
    void omittedAndUnchangedValuesLeaveGroupAndHistoryAsTheyWere() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long groupId = createGroup(owner, "{\"name\":\"Volejbal\",\"description\":\"Středa\"}");
            long version = version(owner, groupId);

            JsonNode result = http.json(http.patch(owner, GROUPS + "/" + groupId,
                    "{\"name\":\"Volejbal\",\"version\":" + version + "}"));

            assertThat(result.get("description").asString()).isEqualTo("Středa");
            assertThat(result.get("version").asLong()).isEqualTo(version);
            assertThat(history(groupId)).isEmpty();
        }
    }

    /**
     * AC8, AC9: a change based on an outdated version is rejected with 409 and the newer data is kept.
     */
    @Test
    void changeBasedOnOutdatedVersionDoesNotOverwriteNewerData() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long groupId = createGroup(owner, "{\"name\":\"Běh\"}");
            long readVersion = version(owner, groupId);

            // First tab saves its change ...
            assertThat(http.patch(owner, GROUPS + "/" + groupId,
                    "{\"name\":\"Běh Poruba\",\"version\":" + readVersion + "}").statusCode()).isEqualTo(200);
            // ... the second tab still has the old version and must not overwrite it.
            HttpResponse<String> stale = http.patch(owner, GROUPS + "/" + groupId,
                    "{\"name\":\"Běh Zábřeh\",\"version\":" + readVersion + "}");

            assertThat(stale.statusCode()).isEqualTo(409);
            assertThat(stale.headers().firstValue("Content-Type")).hasValueSatisfying(
                    value -> assertThat(value).startsWith("application/problem+json"));
            assertThat(http.json(stale).get("detail").asString())
                    .isEqualTo("The group was changed in the meantime. Reload it and try again.");
            assertThat(http.json(http.get(owner, GROUPS + "/" + groupId)).get("name").asString())
                    .isEqualTo("Běh Poruba");
            assertThat(history(groupId)).hasSize(1);
        }
    }

    /**
     * AC4: a secondary owner, a member and a non-member of a public group get 403; a non-member of a private
     * group does not even learn it exists (404). A request without CSRF is rejected too. Nothing changes.
     */
    @Test
    void onlyOwnerMayChangeGroup() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient deputy = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient();
             HttpClient stranger = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long publicGroup = createGroup(owner, "{\"name\":\"Veřejná\",\"visibility\":\"PUBLIC\"}");
            long privateGroup = createGroup(owner, "{\"name\":\"Soukromá\",\"visibility\":\"PRIVATE\"}");
            String deputyLogin = HttpTestSupport.uniqueLogin("deputy");
            http.registerAndLogin(deputy, deputyLogin);
            addMembership(publicGroup, deputyLogin, "SECONDARY_OWNER");
            String memberLogin = HttpTestSupport.uniqueLogin("member");
            http.registerAndLogin(member, memberLogin);
            addMembership(publicGroup, memberLogin, "MEMBER");
            http.registerAndLogin(stranger, HttpTestSupport.uniqueLogin("stranger"));
            long publicVersion = version(owner, publicGroup);
            long privateVersion = version(owner, privateGroup);
            String renamePublic = "{\"name\":\"Hacked\",\"version\":" + publicVersion + "}";

            for (HttpClient client : List.of(deputy, member, stranger))
            {
                HttpResponse<String> response = http.patch(client, GROUPS + "/" + publicGroup, renamePublic);
                assertThat(response.statusCode()).isEqualTo(403);
                assertThat(http.json(response).get("title").asString()).isEqualTo("Operation not allowed");
            }
            assertThat(http.patch(stranger, GROUPS + "/" + privateGroup,
                    "{\"name\":\"Hacked\",\"version\":" + privateVersion + "}").statusCode()).isEqualTo(404);
            assertThat(http.send(owner, "PATCH", GROUPS + "/" + publicGroup, renamePublic, null).statusCode())
                    .isEqualTo(403);

            assertThat(http.json(http.get(owner, GROUPS + "/" + publicGroup)).get("name").asString())
                    .isEqualTo("Veřejná");
            assertThat(http.json(http.get(owner, GROUPS + "/" + privateGroup)).get("name").asString())
                    .isEqualTo("Soukromá");
            assertThat(history(publicGroup)).isEmpty();
            assertThat(history(privateGroup)).isEmpty();
        }
    }

    /**
     * AC3, AC6: invalid changes are rejected with Problem Details and the original data is not damaged.
     */
    @Test
    void invalidChangesAreRejectedWithoutDamagingData() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long groupId = createGroup(owner, "{\"name\":\"Tenis\",\"description\":\"Kurty\"}");
            long version = version(owner, groupId);
            String path = GROUPS + "/" + groupId;

            // One case per distinct server path: business validation, Bean Validation and JSON parsing.
            assertBadRequest(http.patch(owner, path, "{\"version\":" + version + "}"));
            assertBadRequest(http.patch(owner, path, "{\"name\":\"   \",\"version\":" + version + "}"));
            assertBadRequest(http.patch(owner, path, "{\"name\":\"" + "x".repeat(101) + "\",\"version\":"
                    + version + "}"));
            assertBadRequest(http.patch(owner, path, "{\"name\":\"Null\\u0000Byte\",\"version\":" + version + "}"));
            assertBadRequest(http.patch(owner, path, "{\"name\":\"Tenis 2\"}"));
            assertBadRequest(http.patch(owner, path, "{\"visibility\":\"SECRET\",\"version\":" + version + "}"));
            assertBadRequest(http.patch(owner, path, "{\"valid\":false,\"version\":" + version + "}"));
            assertBadRequest(http.patch(owner, path, "{\"name\":"));

            JsonNode group = http.json(http.get(owner, path));
            assertThat(group.get("name").asString()).isEqualTo("Tenis");
            assertThat(group.get("description").asString()).isEqualTo("Kurty");
            assertThat(group.get("version").asLong()).isEqualTo(version);
            assertThat(history(groupId)).isEmpty();
        }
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

    private List<Map<String, Object>> history(long groupId)
    {
        return jdbcTemplate.queryForList("SELECT ATTRIBUTE_NAME, OLD_VALUE, NEW_VALUE, CHANGED_BY, CHANGED_BY_TYPE, "
                + "CHANGED_AT, MEMBER_USER_ID FROM T_GROUP_HISTORY WHERE GROUP_ID = ? AND MEMBER_USER_ID IS NULL "
                + "ORDER BY ID", groupId);
    }

    private long userId(String login)
    {
        Long id = jdbcTemplate.queryForObject("SELECT ID FROM T_USER WHERE LOGIN = ?", Long.class, login);
        assertThat(id).isNotNull();

        return id;
    }

    /**
     * Inserts an active membership directly; adding members is a later story without an endpoint yet.
     */
    private void addMembership(long groupId, String login, String role)
    {
        long userId = userId(login);
        jdbcTemplate.update("INSERT INTO T_GROUP_MEMBERSHIP (GROUP_ID, USER_ID, ROLE, STATUS, CREATED_AT, "
                        + "CREATED_BY_OBJECT_ID, CREATED_BY_OBJECT_TYPE, VERSION) VALUES (?, ?, ?, 'ACTIVE', ?, ?, 'USER', 0)",
                groupId, userId, role, OffsetDateTime.now(ZoneOffset.UTC).minusDays(1), userId);
    }

    private static void assertBadRequest(HttpResponse<String> response)
    {
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                value -> assertThat(value).startsWith("application/problem+json"));
        assertThat(response.body()).contains("Invalid group data")
                .doesNotContain("SECRET", "trace", "exception");
    }
}
