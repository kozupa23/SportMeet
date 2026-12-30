package cz.osu.sportmeet;

import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import cz.osu.sportmeet.user.persistence.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * KAN-135: real REST-layer registration against an isolated PostgreSQL 18 database.
 * Existing H2 tests stay untouched. Each request commits in the application's own
 * transaction; there is deliberately NO @Transactional on the test class.
 *
 * Requires Docker and org.testcontainers:testcontainers-postgresql (Boot 4 BOM).
 * Flyway migrates a fresh container database. Test data uses unique identifiers.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class KAN135PostgreSQLIntegrationTest {

    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:18-alpine")
                    .withDatabaseName("sportmeet_kan135")
                    .withUsername("sportmeet_test")
                    .withPassword("test_only_not_a_real_secret");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository users;
    @Autowired private PasswordEncoder encoder;
    @Autowired private JdbcTemplate jdbc;

    private static String unique() {
        return "kan135" + UUID.randomUUID().toString().replace("-", "").substring(0, 15);
    }

    private static String json(String login, String email, String password) {
        return "{\"login\":\"" + login + "\",\"displayName\":\"KAN 135 Tester\",\"email\":\""
                + email + "\",\"password\":\"" + password + "\"}";
    }

    private long userRows(String login) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM T_USER WHERE LOGIN = ?", Long.class, login);
    }

    @Test
    void shouldCommitCanonicalActiveUserWithSecurePasswordAndNoMembership() throws Exception {
        String login = unique();
        String email = login + "@example.com";
        String password = "safe-password-123";

        var response = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("  " + login.toUpperCase() + " ", "  " + email.toUpperCase() + " ", password)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.login").value(login))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.state").value("ACTIVE"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn().getResponse();

        // Read AFTER the HTTP transaction finished (no test-level rollback).
        var saved = users.findAll().stream()
                .filter(user -> user.getLogin().equals(login))
                .findFirst().orElseThrow();
        assertThat(response.getHeader("Location")).isEqualTo("/api/v1/users/" + saved.getId());
        assertThat(userRows(login)).isEqualTo(1);
        assertThat(saved.getEmail()).isEqualTo(email);
        assertThat(saved.getPasswordHash()).isNotEqualTo(password);
        assertThat(encoder.matches(password, saved.getPasswordHash())).isTrue();
        assertThat(saved.getDataInfo().getCreatedByObjectType()).isEqualTo(DataInfoObjectType.SYSTEM);
        assertThat(saved.getDataInfo().getModified()).isEmpty();
        assertThat(saved.getVersion()).isNotNull();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE USER_ID = ?",
                Long.class, saved.getId())).isZero();
    }

    @Test
    void shouldRejectCaseInsensitiveDuplicateLoginWithoutSideEffects() throws Exception {
        String login = unique();
        String email = login + "@example.com";
        mockMvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON)
                .content(json(login, email, "safe-password-123"))).andExpect(status().isCreated());
        long before = users.count();

        mockMvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON)
                .content(json(login.toUpperCase(), unique() + "@example.com", "safe-password-456")))
                .andExpect(status().isConflict());
        assertThat(users.count()).isEqualTo(before);
        assertThat(userRows(login)).isEqualTo(1);
    }

    @Test
    void shouldRejectCaseInsensitiveDuplicateEmailWithoutSideEffects() throws Exception {
        String login = unique();
        String email = login + "@example.com";
        mockMvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON)
                .content(json(login, email, "safe-password-123"))).andExpect(status().isCreated());
        long before = users.count();

        String otherLogin = unique();
        mockMvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON)
                .content(json(otherLogin, email.toUpperCase(), "safe-password-456")))
                .andExpect(status().isConflict());
        assertThat(users.count()).isEqualTo(before);
        assertThat(userRows(otherLogin)).isZero();
    }

    @Test
    void shouldRejectInvalidEmailWithoutPersisting() throws Exception {
        String login = unique();
        mockMvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON)
                .content(json(login, "not-an-email", "safe-password-123")))
                .andExpect(status().isBadRequest());
        assertThat(userRows(login)).isZero();
    }

    @Test
    void shouldRejectMissingDisplayNameWithoutPersisting() throws Exception {
        String login = unique();
        mockMvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"" + login + "\",\"email\":\"" + login
                        + "@example.com\",\"password\":\"safe-password-123\"}"))
                .andExpect(status().isBadRequest());
        assertThat(userRows(login)).isZero();
    }

    /**
     * Controlled PostgreSQL failure at INSERT time; ensures transaction rolls back.
     * Temporary trigger only affects this uniquely named user and is always removed.
     */
    @Test
    void shouldNotPersistUserWhenDatabaseRejectsInsert() throws Exception {
        String login = unique();
        String email = login + "@example.com";
        String functionName = "kan135_fail_registration";
        String triggerName = "kan135_fail_registration_trigger";
        jdbc.execute("CREATE FUNCTION " + functionName + "() RETURNS trigger LANGUAGE plpgsql AS $$ "
                + "BEGIN IF NEW.LOGIN = '" + login + "' THEN "
                + "RAISE EXCEPTION 'KAN135 forced insert failure'; END IF; RETURN NEW; END $$");
        try {
            jdbc.execute("CREATE TRIGGER " + triggerName
                    + " BEFORE INSERT ON T_USER FOR EACH ROW EXECUTE FUNCTION " + functionName + "()");
            try {
                // Depending on the application's exception mapping, MockMvc may return
                // HTTP 5xx or propagate the unhandled persistence exception.
                try {
                    var result = mockMvc.perform(post("/api/v1/users")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(login, email, "safe-password-123"))).andReturn();
                    assertThat(result.getResponse().getStatus()).isBetween(500, 599);
                } catch (jakarta.servlet.ServletException expectedPersistenceFailure) {
                    assertThat(expectedPersistenceFailure.getCause()).isNotNull();
                }
            } finally {
                jdbc.execute("DROP TRIGGER IF EXISTS " + triggerName + " ON T_USER");
            }
        } finally {
            jdbc.execute("DROP FUNCTION IF EXISTS " + functionName + "()");
        }
        assertThat(userRows(login)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM T_USER WHERE EMAIL = ?", Long.class, email))
                .isZero();
    }
}
