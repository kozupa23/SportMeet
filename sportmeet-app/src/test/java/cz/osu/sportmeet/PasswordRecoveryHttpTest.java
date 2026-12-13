package cz.osu.sportmeet;

import cz.osu.sportmeet.common.mail.EmailMessage;
import cz.osu.sportmeet.common.mail.EmailSender;
import cz.osu.sportmeet.support.HttpTestSupport;
import cz.osu.sportmeet.user.domain.UserHistoryAttribute;
import cz.osu.sportmeet.user.persistence.repository.UserHistoryRepository;
import cz.osu.sportmeet.user.persistence.repository.UserRepository;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/**
 * HTTP and persistence integration tests for the one-time recovery process.
 * Uses H2 in the existing test profile; PostgreSQL concurrency should additionally
 * be covered by Testcontainers when a PostgreSQL test environment is available.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PasswordRecoveryHttpTest
{
    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper mapper;

    @Autowired
    private UserHistoryRepository history;

    @Autowired
    private UserRepository users;

    @MockitoBean
    private EmailSender emailSender;

    @Test
    void recoveryIsSingleUseCreatesAuditEventAndRevokesOldSessions() throws Exception
    {
        HttpTestSupport http = new HttpTestSupport(port, mapper);
        String login = HttpTestSupport.uniqueLogin("reset");
        String oldPassword = HttpTestSupport.DEFAULT_PASSWORD;
        String newPassword = "NewSafePassword-456!";

        try (HttpClient oldClient = HttpTestSupport.newClient();
             HttpClient recoveryClient = HttpTestSupport.newClient())
        {
            http.registerAndLogin(oldClient, login);
            assertThat(http.get(oldClient, "/api/v1/auth/session").statusCode()).isEqualTo(200);

            String payload = mapper.writeValueAsString(Map.of("email", login + "@example.com"));
            assertThat(http.send(recoveryClient, "POST", "/api/v1/auth/password-reset-requests",
                    payload, http.csrf(recoveryClient)).statusCode()).isEqualTo(202);

            ArgumentCaptor<EmailMessage> captured =
                    ArgumentCaptor.forClass(EmailMessage.class);
            verify(emailSender, timeout(5000)).send(captured.capture());

            String emailBody = captured.getValue().body();
            String token = emailBody.split("\\?token=", 2)[1].split("\\s", 2)[0];
            assertThat(token).matches("[A-Za-z0-9_-]{43}");

            String reset = mapper.writeValueAsString(Map.of(
                    "token", token, "newPassword", newPassword, "confirmation", newPassword));

            assertThat(http.send(recoveryClient, "POST", "/api/v1/auth/password-reset", reset,
                    http.csrf(recoveryClient)).statusCode()).isEqualTo(204);

            assertThat(http.send(recoveryClient, "POST", "/api/v1/auth/password-reset", reset,
                    http.csrf(recoveryClient)).statusCode()).isEqualTo(400);

            assertThat(http.get(oldClient, "/api/v1/auth/session").statusCode()).isEqualTo(401);
            assertThat(http.login(oldClient, login, oldPassword).statusCode()).isEqualTo(401);
            assertThat(http.login(oldClient, login, newPassword).statusCode()).isEqualTo(204);

            var user = users.findByLogin(login).orElseThrow();
            var entries = history.findByUserId(user.getId(), PageRequest.of(0, 20));

            assertThat(entries.getContent())
                    .filteredOn(item -> item.getAttributeName() == UserHistoryAttribute.PASSWORD_RESET)
                    .hasSize(1)
                    .allSatisfy(item ->
                    {
                        assertThat(item.getOldValue()).isNull();
                        assertThat(item.getNewValue()).isNull();
                    });
        }
    }

    @Test
    void publicRecoveryEndpointsRequireCsrfAndNeverDiscloseExistence() throws Exception
    {
        HttpTestSupport http = new HttpTestSupport(port, mapper);
        try (HttpClient client = HttpTestSupport.newClient())
        {
            String payload = mapper.writeValueAsString(Map.of("email",
                    "unregistered" + java.util.UUID.randomUUID().toString().replace("-", "") + "@example.com"));
            assertThat(http.send(client, "POST", "/api/v1/auth/password-reset-requests", payload, null)
                    .statusCode()).isEqualTo(403);
            var response = http.send(client, "POST", "/api/v1/auth/password-reset-requests", payload,
                    http.csrf(client));
            assertThat(response.statusCode()).isEqualTo(202);
            assertThat(response.body()).doesNotContain("unregistered", "user", "exists");
        }
    }
}
