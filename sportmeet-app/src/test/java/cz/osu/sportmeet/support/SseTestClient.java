package cz.osu.sportmeet.support;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One open Server-Sent Events stream. It is read in the background and parsed line by line as a browser does it, so
 * text that would break the format breaks the test as well. Close it before its {@link HttpClient}, which waits for
 * running requests.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class SseTestClient implements AutoCloseable
{
    private static final Duration OPENING = Duration.ofSeconds(10);

    private final JsonMapper mapper;
    private final InputStream body;
    private final BlockingQueue<Event> events = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> comments = new LinkedBlockingQueue<>();
    private final CountDownLatch ended = new CountDownLatch(1);

    private SseTestClient(JsonMapper mapper, InputStream body)
    {
        this.mapper = mapper;
        this.body = body;
    }

    /**
     * Opens a stream and waits until the server announces that it is ready.
     *
     * @param client signed-in client
     * @param port   port of the test server
     * @param path   path of the stream
     * @param mapper mapper used for parsing the data
     * @return open stream, whose next event is the first one after {@code ready}
     * @throws Exception if the stream does not open
     */
    public static SseTestClient open(HttpClient client, int port, String path, JsonMapper mapper) throws Exception
    {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Accept", "text/event-stream")
                .timeout(OPENING)
                .build();
        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        SseTestClient stream = new SseTestClient(mapper, response.body());
        try
        {
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                    type -> assertThat(type).startsWith("text/event-stream"));
            assertThat(response.headers().firstValue("Cache-Control")).hasValueSatisfying(
                    value -> assertThat(value).contains("no-store"));
            Thread.ofVirtual().name("sse-test-client").start(stream::read);
            Event ready = stream.next(OPENING);
            assertThat(ready.name()).isEqualTo("ready");
            assertThat(ready.data().isEmpty()).isTrue();
        } catch (AssertionError | Exception failure)
        {
            stream.close();
            throw failure;
        }

        return stream;
    }

    /**
     * Waits for the next event.
     *
     * @param timeout longest time to wait
     * @return next event in the order of arrival
     * @throws InterruptedException if waiting is interrupted
     */
    public Event next(Duration timeout) throws InterruptedException
    {
        Event event = events.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
        assertThat(event).as("event within " + timeout).isNotNull();

        return event;
    }

    /**
     * Waits for the next line that carries no event, by which the server keeps the connection open.
     *
     * @param timeout longest time to wait
     * @return text of the line
     * @throws InterruptedException if waiting is interrupted
     */
    public String nextComment(Duration timeout) throws InterruptedException
    {
        String comment = comments.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
        assertThat(comment).as("comment line within " + timeout).isNotNull();

        return comment;
    }

    /**
     * Waits until the server ends the stream.
     *
     * @param timeout longest time to wait
     * @return events that arrived before the end and were not taken yet
     * @throws InterruptedException if waiting is interrupted
     */
    public List<Event> awaitEnd(Duration timeout) throws InterruptedException
    {
        assertThat(ended.await(timeout.toMillis(), TimeUnit.MILLISECONDS)).as("end within " + timeout).isTrue();
        List<Event> remaining = new ArrayList<>();
        events.drainTo(remaining);

        return remaining;
    }

    /**
     * Drops the connection without telling the server, like a closed tab.
     */
    @Override
    public void close() throws IOException
    {
        body.close();
    }

    private void read()
    {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8)))
        {
            String name = "message";
            StringBuilder data = new StringBuilder();
            for (@Nullable String line = reader.readLine(); line != null; line = reader.readLine())
            {
                if (line.isEmpty())
                {
                    if (!data.isEmpty())
                    {
                        events.add(new Event(name, mapper.readTree(data.toString())));
                    }
                    name = "message";
                    data.setLength(0);
                } else if (line.startsWith(":"))
                {
                    comments.add(line.substring(1).strip());
                } else if (line.startsWith("event:"))
                {
                    name = line.substring("event:".length()).strip();
                } else if (line.startsWith("data:"))
                {
                    data.append(data.isEmpty() ? "" : "\n").append(line.substring("data:".length()));
                } else
                {
                    events.add(new Event("unexpected line", mapper.getNodeFactory().stringNode(line)));
                }
            }
        } catch (IOException exception)
        {
            // The connection was dropped, by either side; that is an end as well.
        } finally
        {
            ended.countDown();
        }
    }

    /**
     * One received event.
     *
     * @param name value of the {@code event} field
     * @param data parsed {@code data} field
     * @author Radek Smiga
     * @since 0.1.0
     */
    public record Event(String name, JsonNode data)
    {
    }
}
