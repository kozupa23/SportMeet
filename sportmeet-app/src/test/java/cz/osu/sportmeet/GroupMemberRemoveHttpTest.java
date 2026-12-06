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
 * HTTP integration coverage for removing a member from a group (US-04-05 "Odebrat člena ze skupiny").
 * Memberships of other roles are inserted directly where the test needs a specific role.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GroupMemberRemoveHttpTest
{
    private static final String GROUPS = "/api/v1/groups";
    private static final String MY_GROUPS = "/api/v1/users/me/groups";
    private static final String ME = "/api/v1/users/me";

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
     * The owner removes a member: the response omits them, the version is raised by one, the membership row is
     * ended (not deleted), the history records one change and the removed user loses access to the group (AC-07).
     */
    @Test
    void ownerRemovesMemberWhoLosesAccess() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient target = HttpTestSupport.newClient())
        {
            String ownerLogin = HttpTestSupport.uniqueLogin("owner");
            http.registerAndLogin(owner, ownerLogin);
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            http.registerAndLogin(target, targetLogin);
            long groupId = createGroup(owner, "{\"name\":\"Florbal\",\"visibility\":\"PRIVATE\"}");
            long otherGroupId = createGroup(owner, "{\"name\":\"Hokej\",\"visibility\":\"PRIVATE\"}");
            long targetId = userId(targetLogin);
            addMembership(groupId, targetLogin, "MEMBER");
            addMembership(otherGroupId, targetLogin, "MEMBER");
            long version = version(owner, groupId);
            Map<String, Object> before = membership(groupId, targetId);

            HttpResponse<String> response = removeMember(owner, groupId, targetId);

            assertThat(response.statusCode()).isEqualTo(200);
            JsonNode detail = http.json(response);
            assertThat(detail.get("myRole").asString()).isEqualTo("OWNER");
            assertThat(detail.get("version").asLong()).isEqualTo(version + 1);
            assertThat(detail.get("members")).noneSatisfy(member ->
                    assertThat(member.get("userId").asLong()).isEqualTo(targetId));
            assertThat(http.patch(owner, GROUPS + "/" + groupId,
                    "{\"name\":\"Florbal Poruba\",\"version\":" + (version + 1) + "}").statusCode()).isEqualTo(200);

            Map<String, Object> after = membership(groupId, targetId);
            assertThat(after.get("STATUS")).isEqualTo("ENDED");
            assertThat(after.get("ENDED_AT")).isNotNull();
            assertThat(after.get("ROLE")).isEqualTo("MEMBER");
            assertThat(after.get("CREATED_AT")).isEqualTo(before.get("CREATED_AT"));
            assertThat(jdbcTemplate.queryForObject("SELECT VALID FROM T_GROUP_MEMBERSHIP WHERE ID = ?",
                    Boolean.class, after.get("ID"))).isTrue();

            List<Map<String, Object>> history = endedHistory(groupId, targetId);
            assertThat(history).hasSize(1);
            Map<String, Object> row = history.get(0);
            assertThat(row.get("OLD_VALUE")).isEqualTo("ACTIVE");
            assertThat(row.get("NEW_VALUE")).isEqualTo("ENDED");
            assertThat(((Number) row.get("MEMBERSHIP_ID")).longValue()).isEqualTo(((Number) after.get("ID")).longValue());
            assertThat(((Number) row.get("CHANGED_BY")).longValue()).isEqualTo(userId(ownerLogin));

            HttpResponse<String> hidden = http.get(target, GROUPS + "/" + groupId);
            assertThat(hidden.statusCode()).isEqualTo(404);
            assertThat(http.json(hidden).get("title").asString()).isEqualTo("Group not found");
            JsonNode myGroups = http.json(http.get(target, MY_GROUPS)).get("content");
            assertThat(myGroups).noneSatisfy(group -> assertThat(group.get("id").asLong()).isEqualTo(groupId));
            assertThat(myGroups).anySatisfy(group -> assertThat(group.get("id").asLong()).isEqualTo(otherGroupId));
            assertThat(http.get(target, ME).statusCode()).isEqualTo(200);
            HttpResponse<String> other = http.get(target, GROUPS + "/" + otherGroupId);
            assertThat(other.statusCode()).isEqualTo(200);
            assertThat(http.json(other).get("members")).isNotEmpty();
        }
    }

    @Test
    void removedMemberOfPublicGroupSeesOnlyBasicInformation() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient target = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            http.registerAndLogin(target, targetLogin);
            long groupId = createGroup(owner, "{\"name\":\"Veřejná\",\"visibility\":\"PUBLIC\"}");
            addMembership(groupId, targetLogin, "MEMBER");

            assertThat(removeMember(owner, groupId, userId(targetLogin)).statusCode()).isEqualTo(200);

            HttpResponse<String> response = http.get(target, GROUPS + "/" + groupId);
            assertThat(response.statusCode()).isEqualTo(200);
            JsonNode detail = http.json(response);
            assertThat(detail.hasNonNull("myRole")).isFalse();
            assertThat(detail.hasNonNull("members")).isFalse();
        }
    }

    /**
     * Only the owner may remove; visibility of the group decides between 403 and 404 for outsiders and a missing
     * CSRF token is rejected. The target membership stays active.
     */
    @Test
    void onlyOwnerMayRemove() throws Exception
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
            addMembership(privateGroup, memberLogin, "MEMBER");
            http.registerAndLogin(stranger, HttpTestSupport.uniqueLogin("stranger"));
            long memberId = userId(memberLogin);

            for (HttpClient client : List.of(deputy, member, stranger))
            {
                HttpResponse<String> response = removeMember(client, publicGroup, memberId);
                assertThat(response.statusCode()).isEqualTo(403);
                assertThat(http.json(response).get("title").asString()).isEqualTo("Operation not allowed");
            }
            HttpResponse<String> hidden = removeMember(stranger, privateGroup, memberId);
            assertThat(hidden.statusCode()).isEqualTo(404);
            assertThat(http.json(hidden).get("title").asString()).isEqualTo("Group not found");
            assertThat(http.send(owner, "DELETE", GROUPS + "/" + publicGroup + "/members/" + memberId, null, null)
                    .statusCode()).isEqualTo(403);
            try (HttpClient anonymous = HttpTestSupport.newClient())
            {
                assertThat(http.send(anonymous, "DELETE", GROUPS + "/" + publicGroup + "/members/" + memberId, null,
                        http.csrf(anonymous)).statusCode()).isEqualTo(401);
            }

            assertThat(membership(publicGroup, memberId).get("STATUS")).isEqualTo("ACTIVE");
            assertThat(membership(privateGroup, memberId).get("STATUS")).isEqualTo("ACTIVE");
        }
    }

    @Test
    void ownerAndSecondaryOwnerCannotBeRemoved() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            String ownerLogin = HttpTestSupport.uniqueLogin("owner");
            http.registerAndLogin(owner, ownerLogin);
            long groupId = createGroup(owner, "{\"name\":\"Judo\"}");
            String deputyLogin = HttpTestSupport.uniqueLogin("deputy");
            registerUser(deputyLogin);
            addMembership(groupId, deputyLogin, "SECONDARY_OWNER");

            HttpResponse<String> self = removeMember(owner, groupId, userId(ownerLogin));
            assertThat(self.statusCode()).isEqualTo(409);
            assertThat(http.json(self).get("title").asString()).isEqualTo("Member cannot be removed");
            assertThat(http.json(self).get("detail").asString()).isEqualTo("The group owner cannot be removed.");
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? "
                    + "AND ROLE = 'OWNER' AND STATUS = 'ACTIVE'", Integer.class, groupId)).isEqualTo(1);

            HttpResponse<String> deputy = removeMember(owner, groupId, userId(deputyLogin));
            assertThat(deputy.statusCode()).isEqualTo(409);
            assertThat(http.json(deputy).get("title").asString()).isEqualTo("Member cannot be removed");
            assertThat(http.json(deputy).get("detail").asString())
                    .isEqualTo("Members with this role cannot be removed.");
            assertThat(membership(groupId, userId(deputyLogin)).get("STATUS")).isEqualTo("ACTIVE");
        }
    }

    @Test
    void repeatedRemovalIsRejectedWithoutSecondHistoryEntry() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long groupId = createGroup(owner, "{\"name\":\"Box\"}");
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            registerUser(targetLogin);
            addMembership(groupId, targetLogin, "MEMBER");
            long targetId = userId(targetLogin);

            assertThat(removeMember(owner, groupId, targetId).statusCode()).isEqualTo(200);
            HttpResponse<String> second = removeMember(owner, groupId, targetId);

            assertThat(second.statusCode()).isEqualTo(409);
            assertThat(http.json(second).get("title").asString()).isEqualTo("Membership already ended");
            assertThat(http.json(second).get("detail").asString()).isEqualTo("The membership has already ended.");
            assertThat(endedHistory(groupId, targetId)).hasSize(1);
        }
    }

    /**
     * A removed user may be added again as a new membership; the ended row is kept untouched and the new one can
     * be ended too, each with its own history entry.
     */
    @Test
    void removedMemberCanJoinAgainAndBeRemovedAgain() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long groupId = createGroup(owner, "{\"name\":\"Plavání\"}");
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            registerUser(targetLogin);
            addMembership(groupId, targetLogin, "MEMBER");
            long targetId = userId(targetLogin);
            assertThat(removeMember(owner, groupId, targetId).statusCode()).isEqualTo(200);
            Object firstEndedAt = jdbcTemplate.queryForObject(
                    "SELECT ENDED_AT FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? AND USER_ID = ?", Object.class,
                    groupId, targetId);

            HttpResponse<String> added = http.send(owner, "POST", GROUPS + "/" + groupId + "/members",
                    "{\"login\":\"" + targetLogin + "\"}", http.csrf(owner));

            assertThat(added.statusCode()).isEqualTo(201);
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? "
                    + "AND USER_ID = ? AND STATUS = 'ACTIVE'", Integer.class, groupId, targetId)).isEqualTo(1);
            assertThat(jdbcTemplate.queryForObject("SELECT ENDED_AT FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? "
                    + "AND USER_ID = ? AND STATUS = 'ENDED'", Object.class, groupId, targetId))
                    .isEqualTo(firstEndedAt);

            assertThat(removeMember(owner, groupId, targetId).statusCode()).isEqualTo(200);

            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? "
                    + "AND USER_ID = ? AND STATUS = 'ENDED'", Integer.class, groupId, targetId)).isEqualTo(2);
            List<Map<String, Object>> history = endedHistory(groupId, targetId);
            assertThat(history).hasSize(2);
            assertThat(history).extracting(row -> row.get("MEMBERSHIP_ID")).doesNotHaveDuplicates();
        }
    }

    @Test
    void unknownUserAndMemberOfOtherGroupAreNotFound() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long groupId = createGroup(owner, "{\"name\":\"Squash\"}");
            long otherGroupId = createGroup(owner, "{\"name\":\"Šachy\"}");
            String otherLogin = HttpTestSupport.uniqueLogin("other");
            registerUser(otherLogin);
            addMembership(otherGroupId, otherLogin, "MEMBER");
            long otherId = userId(otherLogin);

            HttpResponse<String> unknown = removeMember(owner, groupId, 999999999L);
            assertThat(unknown.statusCode()).isEqualTo(404);
            assertThat(http.json(unknown).get("title").asString()).isEqualTo("Member not found");
            assertThat(http.json(unknown).get("detail").asString()).isEqualTo("The user is not a member of the group.");

            HttpResponse<String> foreign = removeMember(owner, groupId, otherId);
            assertThat(foreign.statusCode()).isEqualTo(404);
            assertThat(http.json(foreign).get("title").asString()).isEqualTo("Member not found");
            assertThat(membership(otherGroupId, otherId).get("STATUS")).isEqualTo("ACTIVE");
        }
    }

    @Test
    void invalidGroupAndInvalidIdentifiersAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            http.registerAndLogin(owner, HttpTestSupport.uniqueLogin("owner"));
            long groupId = createGroup(owner, "{\"name\":\"Tenis\"}");
            long invalidGroup = createGroup(owner, "{\"name\":\"Zrušená\"}");
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            registerUser(targetLogin);
            addMembership(invalidGroup, targetLogin, "MEMBER");
            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", invalidGroup);

            HttpResponse<String> gone = removeMember(owner, invalidGroup, userId(targetLogin));
            assertThat(gone.statusCode()).isEqualTo(404);
            assertThat(http.json(gone).get("title").asString()).isEqualTo("Group not found");
            assertThat(membership(invalidGroup, userId(targetLogin)).get("STATUS")).isEqualTo("ACTIVE");

            for (String userId : List.of("abc", "99999999999999999999"))
            {
                HttpResponse<String> response = http.send(owner, "DELETE",
                        GROUPS + "/" + groupId + "/members/" + userId, null, http.csrf(owner));
                assertThat(response.statusCode()).isEqualTo(400);
                assertThat(http.json(response).get("detail").asString()).isEqualTo("User identifier must be a number.");
            }
            HttpResponse<String> badGroup = http.send(owner, "DELETE", GROUPS + "/abc/members/1", null,
                    http.csrf(owner));
            assertThat(badGroup.statusCode()).isEqualTo(400);
            assertThat(http.json(badGroup).get("detail").asString()).isEqualTo("Group identifier must be a number.");
        }
    }

    @Test
    void inactiveOwnerCannotRemove() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            String ownerLogin = HttpTestSupport.uniqueLogin("owner");
            http.registerAndLogin(owner, ownerLogin);
            long groupId = createGroup(owner, "{\"name\":\"Golf\"}");
            String targetLogin = HttpTestSupport.uniqueLogin("target");
            registerUser(targetLogin);
            addMembership(groupId, targetLogin, "MEMBER");
            jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE LOGIN = ?", ownerLogin);

            HttpResponse<String> response = removeMember(owner, groupId, userId(targetLogin));

            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(http.json(response).get("title").asString()).isEqualTo("User account not active");
            assertThat(membership(groupId, userId(targetLogin)).get("STATUS")).isEqualTo("ACTIVE");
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

    private HttpResponse<String> removeMember(HttpClient client, long groupId, long userId) throws Exception
    {
        return http.send(client, "DELETE", GROUPS + "/" + groupId + "/members/" + userId, null, http.csrf(client));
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

    /**
     * Returns the single membership row of the user in the group (tests keep at most one per user and group).
     */
    private Map<String, Object> membership(long groupId, long userId)
    {
        return jdbcTemplate.queryForMap("SELECT ID, ROLE, STATUS, CREATED_AT, ENDED_AT FROM T_GROUP_MEMBERSHIP "
                + "WHERE GROUP_ID = ? AND USER_ID = ?", groupId, userId);
    }

    private List<Map<String, Object>> endedHistory(long groupId, long userId)
    {
        return jdbcTemplate.queryForList("SELECT OLD_VALUE, NEW_VALUE, CHANGED_BY, MEMBERSHIP_ID FROM T_GROUP_HISTORY "
                + "WHERE GROUP_ID = ? AND MEMBER_USER_ID = ? AND ATTRIBUTE_NAME = 'MEMBERSHIP_STATUS' "
                + "AND NEW_VALUE = 'ENDED' ORDER BY ID", groupId, userId);
    }

    private void addMembership(long groupId, String login, String role)
    {
        long userId = userId(login);
        jdbcTemplate.update("INSERT INTO T_GROUP_MEMBERSHIP (GROUP_ID, USER_ID, ROLE, STATUS, CREATED_AT, "
                        + "CREATED_BY_OBJECT_ID, CREATED_BY_OBJECT_TYPE, VERSION) VALUES (?, ?, ?, 'ACTIVE', ?, ?, 'USER', 0)",
                groupId, userId, role, OffsetDateTime.now(ZoneOffset.UTC).minusDays(1), userId);
    }
}
