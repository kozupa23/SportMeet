package cz.osu.sportmeet;

import cz.osu.sportmeet.discussion.application.realtime.DiscussionStreams;
import cz.osu.sportmeet.support.DiscussionTestData;
import cz.osu.sportmeet.support.HttpTestSupport;
import cz.osu.sportmeet.support.SseTestClient;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Tests how long a discussion stream lives and what it costs the server. It has its own application with short times
 * and only two database connections.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "sportmeet.discussion.stream.timeout=PT4S",
        "sportmeet.discussion.stream.keep-alive=PT0.3S",
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.url=jdbc:h2:mem:stream_lifecycle;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
@Timeout(60)
class EventDiscussionStreamLifecycleTest
{
    private static final Duration SOON = Duration.ofSeconds(10);
    private static final String SECRET = "Secret text of the comment";

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper mapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DiscussionStreams streams;

    private HttpTestSupport http;
    private HttpClient client;
    private String discussionPath;
    private long threadId;

    @BeforeEach
    void createDiscussion() throws Exception
    {
        http = new HttpTestSupport(port, mapper);
        client = HttpTestSupport.newClient();
        String login = HttpTestSupport.uniqueLogin("owner");
        http.registerAndLogin(client, login);
        long groupId = http.json(http.send(client, "POST", "/api/v1/groups",
                "{\"name\":\"Florbal\",\"visibility\":\"PRIVATE\"}", http.csrf(client))).get("id").asLong();
        DiscussionTestData data = new DiscussionTestData(jdbcTemplate);
        long ownerId = data.userId(login);
        long eventId = data.event(groupId, ownerId, "Training");
        threadId = data.thread(data.eventDiscussion(eventId, ownerId), ownerId, "Transport",
                OffsetDateTime.parse("2026-12-20T17:05:00Z"));
        discussionPath = "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion";
    }

    @AfterEach
    void forgetStreams()
    {
        await().atMost(SOON).until(() -> streams.openStreams() == 0);
        client.close();
    }

    /**
     * With a connection held by every stream, the third stream would already wait for a free one.
     */
    @Test
    void openStreamsHoldNoDatabaseConnection() throws Exception
    {
        List<SseTestClient> opened = new ArrayList<>();
        try
        {
            for (int i = 0; i < 4; i++)
            {
                opened.add(open());
            }

            assertThat(http.get(client, discussionPath).statusCode()).isEqualTo(200);
            assertThat(streams.openStreams()).isEqualTo(4);
        } finally
        {
            for (SseTestClient stream : opened)
            {
                stream.close();
            }
        }
    }

    @Test
    void endsAfterItsLifetimeAndCanBeReopened(CapturedOutput output) throws Exception
    {
        try (SseTestClient stream = open())
        {
            assertThat(stream.awaitEnd(SOON)).isEmpty();
        }
        await().atMost(SOON).until(() -> streams.openStreams() == 0);

        try (SseTestClient reopened = open())
        {
            assertThat(streams.openStreams()).isEqualTo(1);
            assertThat(reopened.nextComment(SOON)).isEqualTo("keep-alive");
        }
        assertThat(output).doesNotContain("AsyncRequestTimeoutException");
    }

    @Test
    void sendsKeepAlive() throws Exception
    {
        try (SseTestClient stream = open())
        {
            assertThat(stream.nextComment(SOON)).isEqualTo("keep-alive");
            assertThat(stream.nextComment(SOON)).isEqualTo("keep-alive");
        }
    }

    /**
     * The server learns about a closed tab only by writing to it. That is ordinary, so it is not an error, and it
     * must not wait for the end of the lifetime.
     */
    @Test
    void forgetsAClientThatDisappeared(CapturedOutput output) throws Exception
    {
        SseTestClient stream = open();
        stream.close();

        assertThat(http.send(client, "POST", discussionPath + "/threads/" + threadId + "/comments",
                mapper.writeValueAsString(Map.of("content", SECRET)), http.csrf(client)).statusCode()).isEqualTo(201);

        await().atMost(Duration.ofSeconds(2)).until(() -> streams.openStreams() == 0);
        // The container finishes the request only after the stream was forgotten and could still log an error.
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(2)).untilAsserted(
                () -> assertThat(output).doesNotContain(SECRET, " ERROR ", "Exception"));
    }

    /**
     * Spring answers HEAD by the method for GET and throws the body away. The keep-alive would then never fail, so
     * the server would hold a connection of a client that left long ago.
     */
    @Test
    void headOpensNoStream() throws Exception
    {
        HttpResponse<Void> response = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + discussionPath + "/stream"))
                        .method("HEAD", HttpRequest.BodyPublishers.noBody())
                        .timeout(SOON).build(), HttpResponse.BodyHandlers.discarding());

        assertThat(response.statusCode()).isEqualTo(405);
        assertThat(response.headers().firstValue("Allow")).hasValue("GET");
        assertThat(streams.openStreams()).isZero();
    }

    private SseTestClient open() throws Exception
    {
        return SseTestClient.open(client, port, discussionPath + "/stream", mapper);
    }
}
