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
 * KAN-132: Duplicate email rejection, response safety and database integrity.
 * Uses the existing test profile and Flyway schema in backend CI.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class Kan132DuplicateEmailIntegrityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void rejectedDuplicateEmailPreservesOriginalAccount() throws Exception {
        String id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String originalLogin = "kan132ci" + id;
        String duplicateLogin = "kan132other" + id;
        String email = "kan132-" + id + "@example.test";

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(originalLogin, "Original User", email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("ACTIVE"));

        var originalBefore = jdbc.queryForMap(
                "SELECT * FROM T_USER WHERE LOGIN = ?", originalLogin);
        Long countBefore = jdbc.queryForObject(
                "SELECT COUNT(*) FROM T_USER", Long.class);

        // The second user has a different login and a differently cased email.
        var rejected = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(duplicateLogin, "Duplicate User", email.toUpperCase())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("User already exists"))
                .andReturn().getResponse();

        // The error must not echo submitted identity values or database internals.
        String errorBody = rejected.getContentAsString();
        assertThat(errorBody)
                .doesNotContain(email, email.toUpperCase(), originalLogin,
                        duplicateLogin, "UQ_T_USER_EMAIL", "T_USER", "SQLException");

        var originalAfter = jdbc.queryForMap(
                "SELECT * FROM T_USER WHERE LOGIN = ?", originalLogin);
        Long countAfter = jdbc.queryForObject(
                "SELECT COUNT(*) FROM T_USER", Long.class);
        Long emailCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM T_USER WHERE EMAIL = ?", Long.class, email);
        Long duplicateLoginCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM T_USER WHERE LOGIN = ?", Long.class, duplicateLogin);

        assertThat(originalAfter).isEqualTo(originalBefore);
        assertThat(countAfter).isEqualTo(countBefore);
        assertThat(emailCount).isEqualTo(1L);
        assertThat(duplicateLoginCount).isZero();
    }

    @Test
    void databaseRejectsDuplicateEmailIndependentlyOfApi() throws Exception {
        String id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String email = "kan132-db-" + id + "@example.test";

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload("kan132db" + id, "Original User", email)))
                .andExpect(status().isCreated());

        // Bypass application checks: the unique EMAIL constraint must reject it.
        assertThatThrownBy(() -> jdbc.update(
                """
                INSERT INTO T_USER
                    (LOGIN, DISPLAY_NAME, EMAIL, PASSWORD_HASH,
                     STATE, VALID, CREATED_AT, CREATED_BY_OBJECT_TYPE, VERSION)
                VALUES (?, ?, ?, ?, 'ACTIVE', TRUE, CURRENT_TIMESTAMP, 'SYSTEM', 0)
                """,
                "kan132second" + id, "Duplicate User", email,
                "encoded-test-password"
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    private static String payload(String login, String displayName, String email) {
        return """
                {"login":"%s","displayName":"%s",
                 "email":"%s","password":"SafePassword123"}
                """.formatted(login, displayName, email);
    }
}
