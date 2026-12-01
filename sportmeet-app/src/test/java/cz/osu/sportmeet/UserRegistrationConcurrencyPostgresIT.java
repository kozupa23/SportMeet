package cz.osu.sportmeet;

import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * KAN-136: Exercises truly concurrent HTTP registration requests against PostgreSQL.
 *
 * The class is run explicitly with the postgres-test profile; normal H2 tests remain
 * independent of a local PostgreSQL server. Each scenario is repeated in CI.
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("postgres-test")
class UserRegistrationConcurrencyPostgresIT
{
    private static final String PASSWORD = "safe-password-136";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<String> testLogins = new ArrayList<>();

    /** KAN-136: Two users cannot claim the same canonical login concurrently. */
    @RepeatedTest(6)
    void simultaneousRegistrationsWithSameLoginOnlyCreateOneUser() throws Exception
    {
        String login = newLogin();
        assertCollision(login, login + "@example.com",
                login.toUpperCase(Locale.ROOT), "other-" + login + "@example.com");
    }

    /** KAN-136: Two distinct logins cannot claim the same canonical email concurrently. */
    @RepeatedTest(6)
    void simultaneousRegistrationsWithSameEmailOnlyCreateOneUser() throws Exception
    {
        String loginA = newLogin();
        String loginB = newLogin();
        String email = loginA + "@example.com";
        assertCollision(loginA, email, loginB, email.toUpperCase(Locale.ROOT));
    }

    /** KAN-136: Submitting identical registration data concurrently creates one user. */
    @RepeatedTest(6)
    void simultaneousIdenticalRegistrationsOnlyCreateOneUser() throws Exception
    {
        String login = newLogin();
        String email = login + "@example.com";
        assertCollision(login, email, login, email);
    }

    /** KAN-136: Verify that the real PostgreSQL schema enforces both unique identities. */
    @Test
    void postgresqlHasLoginAndEmailUniqueConstraints()
    {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM pg_constraint
                WHERE conrelid = 't_user'::regclass
                  AND contype = 'u'
                  AND conname IN ('uq_t_user_login', 'uq_t_user_email')
                """, Integer.class);
        assertThat(count).isEqualTo(2);
    }

    /** KAN-136: Delete only test-owned rows, including a partially created account. */
    @AfterEach
    void cleanUp()
    {
        for (String login : testLogins)
        {
            jdbcTemplate.update("DELETE FROM T_USER WHERE LOGIN = ?", login);
        }
    }

    private void assertCollision(String loginA, String emailA, String loginB, String emailB) throws Exception
    {
        String canonicalLoginA = loginA.toLowerCase(Locale.ROOT);
        String canonicalLoginB = loginB.toLowerCase(Locale.ROOT);
        String canonicalEmailA = emailA.toLowerCase(Locale.ROOT);
        String canonicalEmailB = emailB.toLowerCase(Locale.ROOT);

        testLogins.add(canonicalLoginA);
        testLogins.add(canonicalLoginB);

        assertThat(candidateRows(canonicalLoginA, canonicalLoginB, canonicalEmailA, canonicalEmailB)).isEmpty();

        Pair results = sendConcurrently(request(loginA, emailA), request(loginB, emailB));
        assertThat(List.of(results.first().statusCode(), results.second().statusCode()))
                .containsExactlyInAnyOrder(201, 409);

        HttpResponse<String> failed = results.first().statusCode() == 409 ? results.first() : results.second();
        assertThat(failed.headers().firstValue("Content-Type"))
                .hasValueSatisfying(contentType -> assertThat(contentType).startsWith("application/problem+json"));
        // No submitted credentials, identities, SQL diagnostics, or stack trace in the error body.
        assertThat(failed.body())
                .doesNotContain(PASSWORD, loginA, loginB, emailA, emailB,
                        "passwordHash", "PSQLException", "org.postgresql", "23505", "uq_t_user");

        List<Map<String, Object>> rows = candidateRows(
                canonicalLoginA, canonicalLoginB, canonicalEmailA, canonicalEmailB);
        assertThat(rows).hasSize(1);
        Map<String, Object> saved = rows.getFirst();
        assertThat(saved.get("login")).isIn(canonicalLoginA, canonicalLoginB);
        assertThat(saved.get("email")).isIn(canonicalEmailA, canonicalEmailB);
        assertThat(saved.get("state")).isEqualTo("ACTIVE");
        assertThat(saved.get("valid")).isEqualTo(true);
        String passwordHash = (String) saved.get("password_hash");
        assertThat(passwordHash).isNotEqualTo(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, passwordHash)).isTrue();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE USER_ID = ?", Integer.class, saved.get("id")))
                .isZero();
    }

    private Pair sendConcurrently(String firstJson, String secondJson) throws Exception
    {
        // Three parties (two worker threads and this test thread) start together.
        // Requests go through the running HTTP server, not sequential MockMvc calls.
        CyclicBarrier start = new CyclicBarrier(3);
        try (HttpClient http = HttpClient.newHttpClient();
             ExecutorService executor = Executors.newFixedThreadPool(2))
        {
            Callable<HttpResponse<String>> firstTask = () ->
            {
                start.await(30, TimeUnit.SECONDS);
                return http.send(httpRequest(firstJson), HttpResponse.BodyHandlers.ofString());
            };
            Callable<HttpResponse<String>> secondTask = () ->
            {
                start.await(30, TimeUnit.SECONDS);
                return http.send(httpRequest(secondJson), HttpResponse.BodyHandlers.ofString());
            };
            Future<HttpResponse<String>> first = executor.submit(firstTask);
            Future<HttpResponse<String>> second = executor.submit(secondTask);
            start.await(30, TimeUnit.SECONDS);
            return new Pair(first.get(45, TimeUnit.SECONDS), second.get(45, TimeUnit.SECONDS));
        }
    }

    private HttpRequest httpRequest(String json)
    {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/users"))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
    }

    private List<Map<String, Object>> candidateRows(String loginA, String loginB,
                                                     String emailA, String emailB)
    {
        return jdbcTemplate.queryForList("""
                SELECT ID, LOGIN, EMAIL, STATE, VALID, PASSWORD_HASH
                FROM T_USER
                WHERE LOGIN IN (?, ?) OR EMAIL IN (?, ?)
                """, loginA, loginB, emailA, emailB);
    }

    private String newLogin()
    {
        return "kan136" + UUID.randomUUID().toString().replace("-", "");
    }

    private String request(String login, String email)
    {
        return "{\"login\":\"" + login + "\",\"displayName\":\"Concurrent Test\",\"email\":\"" + email
                + "\",\"password\":\"" + PASSWORD + "\"}";
    }

    private record Pair(HttpResponse<String> first, HttpResponse<String> second)
    {
    }
}
