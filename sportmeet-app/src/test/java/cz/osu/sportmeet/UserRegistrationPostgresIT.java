package cz.osu.sportmeet;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * KAN-135: Verifies the complete registration path against a real PostgreSQL database.
 *
 * This class intentionally ends in IT, not Test: ordinary H2 Maven tests must not
 * require a running local PostgreSQL server. Run this class explicitly in local/CI
 * PostgreSQL integration-test steps, using the postgres-test Spring profile.
 *
 * The database must be isolated and disposable; credentials are supplied through
 * environment variables and must never be committed.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("postgres-test")
class UserRegistrationPostgresIT
{
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private final List<String> createdLogins = new ArrayList<>();

    /** Removes only users created by these tests, never unrelated test data. */
    @AfterEach
    void cleanUp()
    {
        for (String login : createdLogins)
        {
            jdbcTemplate.update("DELETE FROM T_USER WHERE LOGIN = ?", login);
        }
    }

    /** KAN-135: REST, validation, canonical identity, password hashing and persistence. */
    @Test
    void successfulRegistrationCreatesActiveUserWithoutMembership() throws Exception
    {
        String login = newLogin();
        String email = login + "@example.com";
        String password = "safe-password-135";
        int usersBefore = countUsers();
        int membershipsBefore = countMemberships();

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("  " + login.toUpperCase() + "  ", "Test User", "  " + email.toUpperCase() + "  ", password)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.login").value(login))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.state").value("ACTIVE"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        assertThat(countUsers()).isEqualTo(usersBefore + 1);
        Map<String, Object> saved = row(login);
        Long userId = ((Number) saved.get("id")).longValue();
        assertThat(saved.get("display_name")).isEqualTo("Test User");
        assertThat(saved.get("email")).isEqualTo(email);
        assertThat(saved.get("state")).isEqualTo("ACTIVE");
        assertThat(saved.get("valid")).isEqualTo(true);
        String hash = (String) saved.get("password_hash");
        assertThat(hash).isNotEqualTo(password);
        assertThat(passwordEncoder.matches(password, hash)).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE USER_ID = ?", Integer.class, userId))
                .isZero();
        assertThat(countMemberships()).isEqualTo(membershipsBefore);
    }

    /** KAN-135: Both identity uniqueness checks reject requests without partial writes. */
    @Test
    void duplicateLoginAndEmailAreRejectedWithoutChangingTheOriginalAccount() throws Exception
    {
        String login = newLogin();
        String email = login + "@example.com";
        register(login, email).andExpect(status().isCreated());
        Map<String, Object> original = row(login);
        int usersBefore = countUsers();
        int membershipsBefore = countMemberships();

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(login.toUpperCase(), "Other User", newLogin() + "@example.com", "safe-password-456")))
                .andExpect(status().isConflict());

        String otherLogin = newLogin();
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(otherLogin, "Other User", email.toUpperCase(), "safe-password-456")))
                .andExpect(status().isConflict());

        assertThat(countUsers()).isEqualTo(usersBefore);
        assertThat(countMemberships()).isEqualTo(membershipsBefore);
        assertThat(row(login)).isEqualTo(original);
        assertThat(countByLogin(otherLogin)).isZero();
    }

    /** KAN-135: Invalid input is rejected before an account or membership is written. */
    @Test
    void invalidRegistrationDoesNotWritePartialData() throws Exception
    {
        String login = newLogin();
        int usersBefore = countUsers();
        int membershipsBefore = countMemberships();

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(login, "Test User", "invalid-email", "safe-password-123")))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(login, "Test User", login + "@example.com", "short")))
                .andExpect(status().isBadRequest());

        assertThat(countByLogin(login)).isZero();
        assertThat(countUsers()).isEqualTo(usersBefore);
        assertThat(countMemberships()).isEqualTo(membershipsBefore);
    }

    /** KAN-135: A real PostgreSQL constraint failure rolls back the failed insert. */
    @Test
    void failedDatabaseInsertDoesNotLeavePartialData() throws Exception
    {
        String login = newLogin();
        String email = login + "@example.com";
        register(login, email).andExpect(status().isCreated());
        Map<String, Object> original = row(login);
        int usersBefore = countUsers();
        int membershipsBefore = countMemberships();

        // The INSERT executes in its own transaction so PostgreSQL can roll it
        // back entirely before subsequent consistency queries run.
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status ->
                jdbcTemplate.update(
                        "INSERT INTO T_USER (LOGIN, DISPLAY_NAME, EMAIL, PASSWORD_HASH, STATE, VALID, "
                                + "CREATED_AT, CREATED_BY_OBJECT_TYPE, VERSION) "
                                + "VALUES (?, ?, ?, ?, 'ACTIVE', TRUE, CURRENT_TIMESTAMP, 'SYSTEM', 0)",
                        newLogin(), "Invalid Duplicate", email, "encoded")))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(countUsers()).isEqualTo(usersBefore);
        assertThat(countMemberships()).isEqualTo(membershipsBefore);
        assertThat(row(login)).isEqualTo(original);
    }

    /** KAN-135: Registration is public but other user operations remain protected. */
    @Test
    void protectedUserEndpointStillRequiresAuthentication() throws Exception
    {
        mockMvc.perform(get("/api/v1/users")).andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.ResultActions register(String login, String email) throws Exception
    {
        return mockMvc.perform(post("/api/v1/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content(request(login, "Test User", email, "safe-password-123")));
    }

    private String newLogin()
    {
        String login = "kan135" + UUID.randomUUID().toString().replace("-", "");
        createdLogins.add(login);
        return login;
    }

    private String request(String login, String displayName, String email, String password)
    {
        return "{\"login\":\"" + login + "\",\"displayName\":\"" + displayName
                + "\",\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    private int countUsers()
    {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_USER", Integer.class);
    }

    private int countMemberships()
    {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP", Integer.class);
    }

    private int countByLogin(String login)
    {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_USER WHERE LOGIN = ?", Integer.class, login);
    }

    private Map<String, Object> row(String login)
    {
        return jdbcTemplate.queryForMap("SELECT * FROM T_USER WHERE LOGIN = ?", login);
    }
}
