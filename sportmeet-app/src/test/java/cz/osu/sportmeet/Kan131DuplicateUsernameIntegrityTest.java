package cz.osu.sportmeet;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * KAN-131: Duplicate username rejection and database integrity.
 * Runs in backend CI using the test profile and Flyway schema.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class Kan131DuplicateUsernameIntegrityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void rejectedDuplicatePreservesOriginalAccount() throws Exception {
        String id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String login = "kan131ci" + id;
        String originalEmail = "original-" + id + "@example.test";
        String duplicateEmail = "duplicate-" + id + "@example.test";

        mockMvc.perform(post("/api/v1/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload(login, "Original User", originalEmail)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.state").value("ACTIVE"));

        // Snapshot of the complete original database row.
        var before = jdbc.queryForMap(
            "SELECT * FROM T_USER WHERE LOGIN = ?", login);

        Long countBefore = jdbc.queryForObject(
            "SELECT COUNT(*) FROM T_USER", Long.class);

        // A differently cased duplicate must not create another account.
        mockMvc.perform(post("/api/v1/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload(login.toUpperCase(),
                    "Duplicate User", duplicateEmail)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.title").value("User already exists"));

        var after = jdbc.queryForMap(
            "SELECT * FROM T_USER WHERE LOGIN = ?", login);

        Long countAfter = jdbc.queryForObject(
            "SELECT COUNT(*) FROM T_USER", Long.class);

        Long duplicateCount = jdbc.queryForObject(
            "SELECT COUNT(*) FROM T_USER WHERE EMAIL = ?",
            Long.class, duplicateEmail);

        // No changes to the original row, including its audit metadata.
        assertThat(after).isEqualTo(before);
        assertThat(countAfter).isEqualTo(countBefore);
        assertThat(duplicateCount).isZero();
    }

    @Test
    void databaseRejectsDuplicateLoginIndependentlyOfApi() throws Exception {
        String id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String login = "kan131db" + id;

        mockMvc.perform(post("/api/v1/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload(login, "Original User",
                    "original-" + id + "@example.test")))
            .andExpect(status().isCreated());

        // Bypass application validation to verify the database constraint.
        assertThatThrownBy(() -> jdbc.update(
            """
            INSERT INTO T_USER
                (LOGIN, DISPLAY_NAME, EMAIL, PASSWORD_HASH,
                 STATE, VALID, CREATED_AT, CREATED_BY_OBJECT_TYPE, VERSION)
            VALUES (?, ?, ?, ?, 'ACTIVE', TRUE, CURRENT_TIMESTAMP, 'SYSTEM', 0)
            """,
            login, "Duplicate User",
            "duplicate-" + id + "@example.test", "encoded-test-password"
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    private static String payload(String login, String displayName, String email) {
        return """
                {"login":"%s","displayName":"%s",
                 "email":"%s","password":"SafePassword123"}
                """.formatted(login, displayName, email);
    }
}
