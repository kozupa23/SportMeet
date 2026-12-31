package cz.osu.sportmeet;

import cz.osu.sportmeet.discussion.application.dto.CommentView;
import cz.osu.sportmeet.discussion.application.realtime.CommentCreated;
import cz.osu.sportmeet.support.DiscussionTestData;
import cz.osu.sportmeet.support.HttpTestSupport;
import cz.osu.sportmeet.support.HttpTestSupport.Header;
import cz.osu.sportmeet.support.SseTestClient;
import cz.osu.sportmeet.support.SseTestClient.Event;
import cz.osu.sportmeet.user.api.lookup.UserSummary;
import cz.osu.sportmeet.user.api.recovery.PasswordResetCompleted;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTTP integration coverage for receiving new comments of an event discussion (US-07-05): what arrives, who may
 * listen and what ends an open stream.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class EventDiscussionStreamHttpTest
{
    private static final OffsetDateTime EARLIER = OffsetDateTime.parse("2026-12-20T17:05:00Z");
    private static final Duration SOON = Duration.ofSeconds(10);

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper mapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private HttpTestSupport http;
    private DiscussionTestData data;

    @BeforeEach
    void setUp()
    {
        http = new HttpTestSupport(port, mapper);
        data = new DiscussionTestData(jdbcTemplate);
    }

    /**
     * The text contains everything that has a meaning in the format of the stream, so it would tear the message
     * apart if it were not escaped.
     */
    @Test
    void deliversCommentAndRepliesInTheShapeOfTheList() throws Exception
    {
        String text = "první\n\ndata: druhý\r\nevent: x\n: třetí 🏐 <b>x</b>";
        try (HttpClient author = HttpTestSupport.newClient();
             HttpClient reader = HttpTestSupport.newClient())
        {
            long authorId = data.userId(register(author, "author"));
            Place place = place(createGroup(author, "PRIVATE"), authorId);
            data.addMembership(place.groupId(), data.userId(register(reader, "reader")), "MEMBER");
            try (SseTestClient readerStream = open(reader, place);
                 SseTestClient authorStream = open(author, place))
            {
                JsonNode comment = created(author, place.commentsPath(), text);
                Event received = readerStream.next(SOON);

                assertThat(received.name()).isEqualTo("COMMENT_CREATED");
                assertThat(received.data().propertyNames()).containsExactlyInAnyOrder("type", "context", "comment");
                assertThat(received.data().get("type").asString()).isEqualTo("COMMENT_CREATED");
                JsonNode context = received.data().get("context");
                assertThat(context.propertyNames()).containsExactlyInAnyOrder("type", "eventId", "discussionId");
                assertThat(context.get("type").asString()).isEqualTo("EVENT");
                assertThat(context.get("eventId").asLong()).isEqualTo(place.eventId());
                assertThat(context.get("discussionId").asLong()).isEqualTo(place.discussionId());
                assertThat(received.data().get("comment")).isEqualTo(comment);
                assertThat(received.data().get("comment").get("content").asString()).isEqualTo(text);
                assertThat(listed(reader, place, null)).isEqualTo(comment);
                assertThat(authorStream.next(SOON)).isEqualTo(received);

                long commentId = comment.get("id").asLong();
                JsonNode reply = created(reader, place.repliesPath(commentId), "Tady");
                Event receivedReply = readerStream.next(SOON);

                assertThat(receivedReply.name()).isEqualTo("REPLY_CREATED");
                assertThat(receivedReply.data().get("type").asString()).isEqualTo("REPLY_CREATED");
                assertThat(receivedReply.data().get("comment")).isEqualTo(reply);
                assertThat(receivedReply.data().get("comment").get("parentId").asLong()).isEqualTo(commentId);
                assertThat(listed(author, place, commentId)).isEqualTo(reply);
                assertThat(authorStream.next(SOON)).isEqualTo(receivedReply);

                long replyId = reply.get("id").asLong();
                JsonNode nested = created(author, place.repliesPath(replyId), "Dobře");

                assertThat(readerStream.next(SOON).data().get("comment")).isEqualTo(nested);
                assertThat(nested.get("parentId").asLong()).isEqualTo(replyId);
            }
        }
    }

    @Test
    void keepsEventsApart() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            Place first = place(groupId, ownerId);
            Place second = place(groupId, ownerId);
            try (SseTestClient stream = open(owner, second))
            {
                created(owner, first.commentsPath(), "First event");
                JsonNode expected = created(owner, second.commentsPath(), "Second event");

                assertThat(stream.next(SOON).data().get("comment")).isEqualTo(expected);
            }
        }
    }

    /**
     * The group and its event have the same identifier here, so a comment of the group announced by mistake under that
     * identifier would reach the reader of the event.
     */
    @Test
    void commentsOfTheGroupDoNotReachTheStreamOfItsEvent() throws Exception
    {
        useTheSameIdentifierForTheNextGroupAndEvent();
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            Place event = place(groupId, ownerId);
            assertThat(event.eventId()).isEqualTo(groupId);
            long groupThread = data.thread(data.discussionOfGroup(groupId), ownerId, "Vybavení", EARLIER);
            String groupComments = "/api/v1/groups/" + groupId + "/discussion/threads/" + groupThread + "/comments";
            try (SseTestClient stream = open(owner, event))
            {
                long commentId = created(owner, groupComments, "Group").get("id").asLong();
                created(owner, groupComments + "/" + commentId + "/replies", "Reply in the group");
                JsonNode expected = created(owner, event.commentsPath(), "Event");

                assertThat(stream.next(SOON).data().get("comment")).isEqualTo(expected);
            }
        }
    }

    @Test
    void eventWithoutDiscussionOpensSilently() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            long eventId = data.event(groupId, ownerId, "Training");

            try (SseTestClient stream = SseTestClient.open(owner, port,
                    discussionPath(groupId, eventId) + "/stream", mapper))
            {
                assertThat(stream).isNotNull();
            }
        }
    }

    /**
     * The stream may not reveal more than reading the discussion, not even by a different answer.
     */
    @Test
    void refusesTheSameReadersAsReading() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient stranger = HttpTestSupport.newClient();
             HttpClient anonymous = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            register(stranger, "stranger");
            Place inPublicGroup = place(createGroup(owner, "PUBLIC"), ownerId);
            Place inPrivateGroup = place(createGroup(owner, "PRIVATE"), ownerId);
            Place invalidEvent = place(inPrivateGroup.groupId(), ownerId);
            jdbcTemplate.update("UPDATE T_EVENT SET VALID = FALSE WHERE ID = ?", invalidEvent.eventId());
            Place invalidGroup = place(createGroup(owner, "PUBLIC"), ownerId);
            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", invalidGroup.groupId());

            assertRefusedLikeReading(anonymous, inPublicGroup.path(), 401);
            assertRefusedLikeReading(stranger, inPublicGroup.path(), 403);
            assertRefusedLikeReading(stranger, inPrivateGroup.path(), 404);
            assertRefusedLikeReading(owner,
                    discussionPath(inPublicGroup.groupId(), inPrivateGroup.eventId()), 404);
            assertRefusedLikeReading(owner, invalidEvent.path(), 404);
            assertRefusedLikeReading(owner, invalidGroup.path(), 404);
            assertRefusedLikeReading(owner, "/api/v1/groups/abc/events/1/discussion", 400);
        }
    }

    /**
     * A removed member and a blocked user must not learn even that a comment was added.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void losingAccessEndsAnOpenStream(boolean blocked) throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient leaving = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
            long leavingId = data.userId(register(leaving, "leaving"));
            data.addMembership(place.groupId(), leavingId, "MEMBER");
            try (SseTestClient ownerStream = open(owner, place);
                 SseTestClient leavingStream = open(leaving, place))
            {
                if (blocked)
                {
                    jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE ID = ?", leavingId);
                }
                else
                {
                    data.endMembership(place.groupId(), leavingId);
                }

                JsonNode comment = created(owner, place.commentsPath(), "Only for members");

                assertThat(ownerStream.next(SOON).data().get("comment")).isEqualTo(comment);
                assertThat(leavingStream.awaitEnd(SOON)).isEmpty();
                assertThat(get(leaving, place.path() + "/stream").statusCode()).isEqualTo(blocked ? 403 : 404);
            }
        }
    }

    /**
     * Nobody can write into an invalidated group or event, so the comment was stored just before.
     */
    @ParameterizedTest
    @ValueSource(strings = {"T_GROUP", "T_EVENT"})
    void invalidatedOwnerEndsOpenStreams(String table) throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
            try (SseTestClient stream = open(owner, place))
            {
                jdbcTemplate.update("UPDATE " + table + " SET VALID = FALSE WHERE ID = ?",
                        table.equals("T_GROUP") ? place.groupId() : place.eventId());

                publishCommitted(new CommentCreated(place.eventId(), place.discussionId(),
                        new CommentView(1L, place.threadId(), null, "Late", new UserSummary(1L, "Petr"), EARLIER, 0)));

                assertThat(stream.awaitEnd(SOON)).isEmpty();
            }
        }
    }

    @Test
    void logoutEndsStreamsOfThatUserOnly(CapturedOutput output) throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient leaving = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
            data.addMembership(place.groupId(), data.userId(register(leaving, "leaving")), "MEMBER");
            try (SseTestClient ownerStream = open(owner, place);
                 SseTestClient leavingStream = open(leaving, place))
            {
                assertThat(http.logout(leaving).statusCode()).isEqualTo(204);

                assertThat(leavingStream.awaitEnd(SOON)).isEmpty();
                JsonNode comment = created(owner, place.commentsPath(), "After the logout");
                assertThat(ownerStream.next(SOON).data().get("comment")).isEqualTo(comment);
                assertThat(get(leaving, place.path() + "/stream").statusCode()).isEqualTo(401);
                // The server finishes the ended request once more, although its session no longer exists.
                assertThat(output).doesNotContain(" ERROR ");
            }
        }
    }

    @Test
    void passwordResetEndsStreams() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            String login = register(owner, "owner");
            Place place = place(createGroup(owner, "PRIVATE"), data.userId(login));
            try (SseTestClient stream = open(owner, place))
            {
                publishCommitted(new PasswordResetCompleted(login, OffsetDateTime.now(ZoneOffset.UTC)));

                assertThat(stream.awaitEnd(SOON)).isEmpty();
            }
        }
    }

    private void assertRefusedLikeReading(HttpClient client, String discussionPath, int status) throws Exception
    {
        HttpResponse<String> reading = http.get(client, discussionPath);
        assertThat(reading.statusCode()).isEqualTo(status);

        for (HttpResponse<String> refused : new HttpResponse[]{get(client, discussionPath + "/stream"),
                http.get(client, discussionPath + "/stream")})
        {
            assertThat(refused.statusCode()).isEqualTo(status);
            assertThat(refused.headers().firstValue("Content-Type"))
                    .isEqualTo(reading.headers().firstValue("Content-Type"));
            if (status == 401)
            {
                assertThat(refused.body()).isEqualTo(reading.body());
                continue;
            }
            JsonNode problem = http.json(refused);
            assertThat(problem.get("title")).isEqualTo(http.json(reading).get("title"));
            assertThat(problem.get("detail")).isEqualTo(http.json(reading).get("detail"));
        }
    }

    /**
     * Moves both counters to the same unused number. They only go up, so other tests are not affected.
     */
    private void useTheSameIdentifierForTheNextGroupAndEvent()
    {
        Long next = jdbcTemplate.queryForObject("SELECT GREATEST((SELECT COALESCE(MAX(ID), 0) FROM T_GROUP), "
                + "(SELECT COALESCE(MAX(ID), 0) FROM T_EVENT)) + 1", Long.class);
        jdbcTemplate.execute("ALTER TABLE T_GROUP ALTER COLUMN ID RESTART WITH " + next);
        jdbcTemplate.execute("ALTER TABLE T_EVENT ALTER COLUMN ID RESTART WITH " + next);
    }

    private void publishCommitted(Object event)
    {
        new TransactionTemplate(transactionManager).executeWithoutResult(ignored -> events.publishEvent(event));
    }

    private SseTestClient open(HttpClient client, Place place) throws Exception
    {
        return SseTestClient.open(client, port, place.path() + "/stream", mapper);
    }

    /**
     * Requests a path as a browser opening a stream does.
     */
    private HttpResponse<String> get(HttpClient client, String path) throws Exception
    {
        return http.send(client, "GET", path, null, new Header("Accept", "text/event-stream"));
    }

    private JsonNode created(HttpClient client, String path, String text) throws Exception
    {
        HttpResponse<String> response = http.send(client, "POST", path,
                mapper.writeValueAsString(Map.of("content", text)), http.csrf(client));
        assertThat(response.statusCode()).isEqualTo(201);

        return http.json(response);
    }

    /**
     * Returns the newest comment of a level.
     */
    private JsonNode listed(HttpClient client, Place place, @Nullable Long parentId) throws Exception
    {
        HttpResponse<String> response = http.get(client,
                place.commentsPath() + (parentId == null ? "" : "?parentId=" + parentId));
        assertThat(response.statusCode()).isEqualTo(200);

        return http.json(response).get("content").get(0);
    }

    private String register(HttpClient client, String prefix) throws Exception
    {
        String login = HttpTestSupport.uniqueLogin(prefix);
        http.registerAndLogin(client, login);

        return login;
    }

    private long createGroup(HttpClient owner, String visibility) throws Exception
    {
        HttpResponse<String> response = http.send(owner, "POST", "/api/v1/groups",
                "{\"name\":\"Florbal\",\"visibility\":\"" + visibility + "\"}", http.csrf(owner));
        assertThat(response.statusCode()).isEqualTo(201);

        return http.json(response).get("id").asLong();
    }

    /**
     * Inserts an event of the group with a discussion and one empty thread.
     */
    private Place place(long groupId, long authorId)
    {
        long eventId = data.event(groupId, authorId, "Training");
        long discussionId = data.eventDiscussion(eventId, authorId);
        long threadId = data.thread(discussionId, authorId, "Doprava", EARLIER);

        return new Place(groupId, eventId, discussionId, threadId);
    }

    private static String discussionPath(long groupId, long eventId)
    {
        return "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion";
    }

    /**
     * Identifiers in the URL of a thread.
     */
    private record Place(long groupId, long eventId, long discussionId, long threadId)
    {
        private String path()
        {
            return discussionPath(groupId, eventId);
        }

        private String commentsPath()
        {
            return path() + "/threads/" + threadId + "/comments";
        }

        private String repliesPath(long commentId)
        {
            return commentsPath() + "/" + commentId + "/replies";
        }
    }
}
