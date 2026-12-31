package cz.osu.sportmeet;

import cz.osu.sportmeet.support.DiscussionTestData;
import cz.osu.sportmeet.support.HttpTestSupport;
import cz.osu.sportmeet.support.SseTestClient;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests that open discussions do not hold up a restart. The server waits up to 30 seconds for running requests, and
 * a stream is one of them. The application is started by the test, because it has to be stopped by it.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class EventDiscussionStreamShutdownTest
{
    @Test
    void shutdownDoesNotWaitForOpenStreams() throws Exception
    {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(SportMeetApplication.class)
                .profiles("test")
                .run("--server.port=0", "--spring.datasource.url=jdbc:h2:mem:stream_shutdown;MODE=PostgreSQL;"
                        + "DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
             HttpClient client = HttpTestSupport.newClient())
        {
            int port = context.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
            JsonMapper mapper = context.getBean(JsonMapper.class);
            HttpTestSupport http = new HttpTestSupport(port, mapper);
            String login = HttpTestSupport.uniqueLogin("owner");
            http.registerAndLogin(client, login);
            long groupId = http.json(http.send(client, "POST", "/api/v1/groups",
                    "{\"name\":\"Florbal\",\"visibility\":\"PRIVATE\"}", http.csrf(client))).get("id").asLong();
            DiscussionTestData data = new DiscussionTestData(context.getBean(JdbcTemplate.class));
            long eventId = data.event(groupId, data.userId(login), "Training");
            try (SseTestClient stream = SseTestClient.open(client, port,
                    "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion/stream", mapper))
            {
                long start = System.nanoTime();
                context.close();

                assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
                assertThat(stream.awaitEnd(Duration.ofSeconds(1))).isEmpty();
            }
        }
    }
}
