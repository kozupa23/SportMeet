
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

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * KAN-129: Tests validation of required registration fields.
 * Verifies HTTP responses and ensures no user is created.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class UserRegistrationRequiredFieldsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static final String VALID_JSON = """
            {"login":"kan129user","displayName":"Test User","email":"kan129@example.com","password":"SafePassword123"}
            """;

    /**
     * KAN-129: Sends invalid data directly to the backend,
     * bypassing client-side validation.
     */
    @ParameterizedTest(name = "{index}: {0}")
    @MethodSource("invalidRequests")
    void shouldRejectMissingOrBlankFields(String scenario, String body)
        throws Exception {

        // Count users before the registration request.
        Integer countBefore = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM T_USER", Integer.class);

        // Verify that the API rejects the invalid request.
        mockMvc.perform(post("/api/v1/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.title")
                .value("Invalid registration data"))
            .andExpect(jsonPath("$.detail").isNotEmpty());

        // Verify that no new user was created.
        Integer countAfter = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM T_USER", Integer.class);

        assertThat(countAfter).isEqualTo(countBefore);
    }

    /**
     * KAN-129: Missing, empty and whitespace-only input cases.
     */
    static Stream<Arguments> invalidRequests() {
        return Stream.of(
            // Missing fields
            Arguments.of("Missing login",
                VALID_JSON.replace("\"login\":\"kan129user\",", "")),
            Arguments.of("Missing display name",
                VALID_JSON.replace("\"displayName\":\"Test User\",", "")),
            Arguments.of("Missing email",
                VALID_JSON.replace("\"email\":\"kan129@example.com\",", "")),
            Arguments.of("Missing password",
                VALID_JSON.replace(",\"password\":\"SafePassword123\"", "")),
            Arguments.of("Missing all fields", "{}"),

            // Empty values
            Arguments.of("Empty login",
                VALID_JSON.replace("kan129user", "")),
            Arguments.of("Empty display name",
                VALID_JSON.replace("Test User", "")),
            Arguments.of("Empty email",
                VALID_JSON.replace("kan129@example.com", "")),
            Arguments.of("Empty password",
                VALID_JSON.replace("SafePassword123", "")),

            // Whitespace-only values
            Arguments.of("Whitespace login",
                VALID_JSON.replace("kan129user", "   ")),
            Arguments.of("Whitespace display name",
                VALID_JSON.replace("Test User", "   ")),
            Arguments.of("Whitespace email",
                VALID_JSON.replace("kan129@example.com", "   ")),
            Arguments.of("Whitespace password",
                VALID_JSON.replace("SafePassword123", "         "))
        );
    }
}
