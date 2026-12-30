package cz.osu.sportmeet;

import cz.osu.sportmeet.discussion.application.EventDiscussionAccess;
import cz.osu.sportmeet.discussion.application.realtime.DiscussionStreams;
import cz.osu.sportmeet.support.DiscussionTestData;
import cz.osu.sportmeet.support.HttpTestSupport;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;

/**
 * Tests a stream that is being opened at the very moment its sign-in ends. The request was authenticated in time,
 * but the stream is registered only after all streams of the user have been closed, so nothing else would end it.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Timeout(60)
class EventDiscussionStreamRevocationTest
{
    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper mapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DiscussionStreams streams;

    @MockitoSpyBean
    private EventDiscussionAccess access;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void streamOpenedWhileTheSignInEndsIsRefused(boolean passwordChanged) throws Exception
    {
        HttpTestSupport http = new HttpTestSupport(port, mapper);
        DiscussionTestData data = new DiscussionTestData(jdbcTemplate);
        try (HttpClient client = HttpTestSupport.newClient())
        {
            String login = HttpTestSupport.uniqueLogin("owner");
            http.registerAndLogin(client, login);
            long groupId = http.json(http.send(client, "POST", "/api/v1/groups",
                    "{\"name\":\"Florbal\",\"visibility\":\"PRIVATE\"}", http.csrf(client))).get("id").asLong();
            long eventId = data.event(groupId, data.userId(login), "Training");
            // The check of access runs after the authentication and before the registration.
            doAnswer(call ->
            {
                if (passwordChanged)
                {
                    jdbcTemplate.update(
                            "UPDATE T_USER SET CREDENTIALS_VERSION = CREDENTIALS_VERSION + 1 WHERE LOGIN = ?", login);
                } else
                {
                    assertThat(http.logout(client).statusCode()).isEqualTo(204);
                }

                return call.callRealMethod();
            }).when(access).requireReadAccess(login, groupId, eventId);

            HttpResponse<InputStream> response = client.send(HttpRequest.newBuilder(URI.create("http://localhost:"
                            + port + "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion/stream"))
                    .header("Accept", "text/event-stream").build(), HttpResponse.BodyHandlers.ofInputStream());

            // Closing the body is needed when the stream opens after all, the client would wait for its end.
            try (InputStream body = response.body())
            {
                assertThat(response.statusCode()).isEqualTo(401);
                assertThat(body.readAllBytes()).isEmpty();
                assertThat(streams.openStreams()).isZero();
            }
        }
    }
}
