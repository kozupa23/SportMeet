
package cz.osu.sportmeet;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * KAN-130: Tests invalid and valid registration email formats.
 * Verifies API responses and database persistence.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class UserRegistrationEmailValidationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * KAN-130: Invalid emails must be rejected directly
     * by the backend without creating a user account.
     */
    @ParameterizedTest(name = "{index}: {0}")
    @MethodSource("invalidEmails")
    void shouldRejectInvalidEmail(String scenario, String email)
        throws Exception {

        Integer countBefore = countUsers();

        mockMvc.perform(post("/api/v1/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registrationJson(email)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.title")
                .value("Invalid registration data"))
            .andExpect(jsonPath("$.detail").isNotEmpty());

        // An invalid registration must not create any user.
        assertThat(countUsers()).isEqualTo(countBefore);
    }

    /**
     * KAN-130: Common valid email formats must be accepted.
     * Email addresses are normalized before persistence.
     */
    @ParameterizedTest(name = "{index}: {0}")
    @MethodSource("validEmails")
    void shouldAcceptValidEmail(String scenario, String email)
        throws Exception {

        Integer countBefore = countUsers();

        String normalizedEmail =
            email.strip().toLowerCase(Locale.ROOT);

        mockMvc.perform(post("/api/v1/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registrationJson(email)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.login").value("kan130user"))
            .andExpect(jsonPath("$.email").value(normalizedEmail))
            .andExpect(jsonPath("$.state").value("ACTIVE"));

        // Exactly one new account must exist.
        assertThat(countUsers()).isEqualTo(countBefore + 1);

        // Verify the email stored in the database.
        String storedEmail = jdbcTemplate.queryForObject(
            "SELECT EMAIL FROM T_USER WHERE LOGIN = ?",
            String.class, "kan130user");

        assertThat(storedEmail).isEqualTo(normalizedEmail);
    }

    /**
     * KAN-130: Invalid formats based on current UserValidator.
     */
    static Stream<Arguments> invalidEmails() {
        return Stream.of(
            Arguments.of("Missing @", "user.example.cz"),
            Arguments.of("Missing local part", "@example.cz"),
            Arguments.of("Missing domain", "user@"),
            Arguments.of("Missing domain dot", "user@example"),
            Arguments.of("Multiple @ signs", "user@@example.cz"),
            Arguments.of("Space in local part", "us er@example.cz"),
            Arguments.of("Space in domain", "user@exa mple.cz"),
            Arguments.of("Email longer than 254 characters",
                "a".repeat(245) + "@example.cz")
        );
    }

    /**
     * KAN-130: Valid formats supported by current rules.
     */
    static Stream<Arguments> validEmails() {
        return Stream.of(
            Arguments.of("Standard email", "user@example.cz"),
            Arguments.of("Dot and plus in local part",
                "first.last+tag@example.com"),
            Arguments.of("Uppercase email", "USER@EXAMPLE.CZ"),
            Arguments.of("Email with surrounding spaces",
                "  Mixed.Case@Example.CZ  "),
            Arguments.of("Subdomain", "user@mail.example.cz")
        );
    }

    private String registrationJson(String email) {
        return """
                {
                  "login": "kan130user",
                  "displayName": "Test User",
                  "email": "%s",
                  "password": "SafePassword123"
                }
                """.formatted(email);
    }

    private Integer countUsers() {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM T_USER", Integer.class);
    }
}
