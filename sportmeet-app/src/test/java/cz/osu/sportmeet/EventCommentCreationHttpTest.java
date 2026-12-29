package cz.osu.sportmeet;

import cz.osu.sportmeet.support.DiscussionTestData;
import cz.osu.sportmeet.support.HttpTestSupport;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTTP integration coverage for adding a top-level comment to a thread of an event discussion (US-07-03).
 * Every rejected request is checked to have written nothing.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class EventCommentCreationHttpTest
{
    private static final OffsetDateTime EARLIER = OffsetDateTime.parse("2026-12-20T17:05:00Z");
    private static final String INVALID_REQUEST = "Invalid discussion request";
    private static final String CONTRIBUTION_DENIED = "You are not allowed to contribute to this discussion.";

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper mapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private HttpTestSupport http;
    private DiscussionTestData data;

    @BeforeEach
    void setUp()
    {
        http = new HttpTestSupport(port, mapper);
        data = new DiscussionTestData(jdbcTemplate);
    }

    @Test
    void everyMemberRoleAddsTopLevelComment() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient deputy = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            String ownerLogin = register(owner, "owner");
            long ownerId = data.userId(ownerLogin);
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
            String deputyLogin = register(deputy, "deputy");
            long deputyId = data.userId(deputyLogin);
            data.addMembership(place.groupId(), deputyId, "SECONDARY_OWNER");
            String memberLogin = register(member, "member");
            long memberId = data.userId(memberLogin);
            data.addMembership(place.groupId(), memberId, "MEMBER");

            for (Map.Entry<HttpClient, Long> caller : List.of(Map.entry(owner, ownerId),
                    Map.entry(deputy, deputyId), Map.entry(member, memberId)))
            {
                HttpResponse<String> response = create(caller.getKey(), place, text("Kde je sraz?"));

                assertThat(response.statusCode()).isEqualTo(201);
                assertThat(response.headers().firstValue("Location")).isEmpty();
                JsonNode comment = http.json(response);
                assertThat(comment.get("threadId").asLong()).isEqualTo(place.threadId());
                assertThat(comment.get("parentId").isNull()).isTrue();
                assertThat(comment.get("content").asString()).isEqualTo("Kde je sraz?");
                assertThat(comment.get("author").get("id").asLong()).isEqualTo(caller.getValue());
                assertThat(comment.get("author").get("displayName").asString()).isEqualTo("Sport Fan");
                assertThat(comment.get("replyCount").asLong()).isZero();
                assertThat(response.body())
                        .doesNotContain(ownerLogin, deputyLogin, memberLogin, "@example.com");
                Map<String, Object> row = jdbcTemplate.queryForMap("SELECT THREAD_ID, PARENT_ID, AUTHOR_ID, "
                                + "CREATED_BY_OBJECT_ID, VALID, EDITED_AT FROM T_DISCUSSION_COMMENT WHERE ID = ?",
                        comment.get("id").asLong());
                assertThat(row).containsEntry("THREAD_ID", place.threadId())
                        .containsEntry("PARENT_ID", null)
                        .containsEntry("AUTHOR_ID", caller.getValue())
                        .containsEntry("CREATED_BY_OBJECT_ID", caller.getValue())
                        .containsEntry("VALID", true)
                        .containsEntry("EDITED_AT", null);
            }
        }
    }

    @Test
    void newCommentIsListedFirstAndLooksTheSame() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
            long olderId = data.comment(place.threadId(), null, ownerId, "Older", EARLIER);
            long otherThreadId = data.thread(place.discussionId(), ownerId, "Vybavení", EARLIER);
            OffsetDateTime before = OffsetDateTime.now(ZoneOffset.UTC);

            JsonNode created = http.json(create(owner, place, text("Kde je sraz?")));

            OffsetDateTime after = OffsetDateTime.now(ZoneOffset.UTC);
            JsonNode listed = listed(owner, place);
            assertThat(listed.size()).isEqualTo(2);
            assertThat(listed.get(0)).isEqualTo(created);
            assertThat(listed.get(1).get("id").asLong()).isEqualTo(olderId);
            assertThat(listed(owner, place.inThread(otherThreadId)).size()).isZero();
            String createdAt = created.get("createdAt").asString();
            assertThat(createdAt).endsWith("Z");
            assertThat(OffsetDateTime.parse(createdAt))
                    .isBetween(before.minus(1, ChronoUnit.MILLIS), after.plus(1, ChronoUnit.MILLIS));
        }
    }

    @Test
    void textIsStrippedAndStoredVerbatim() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);

            for (String expected : List.of("Příliš žluťoučký kůň 🏐\n\n\t<script>alert(1)</script> & **sraz**",
                    "a", "x".repeat(2000)))
            {
                HttpResponse<String> response = create(owner, place, text(" \n" + expected + "\t \n"));

                assertThat(jdbcTemplate.queryForObject("SELECT CONTENT FROM T_DISCUSSION_COMMENT WHERE ID = ?",
                        String.class, createdId(response))).isEqualTo(expected);
                assertThat(http.json(response).get("content").asString()).isEqualTo(expected);
            }
        }
    }

    @Test
    void sameTextsCreateSeparateComments() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);

            long first = createdId(create(owner, place, text("Beru auto.")));
            long second = createdId(create(owner, place, text("Beru auto.")));

            assertThat(listed(owner, place).valueStream().map(comment -> comment.get("id").asLong()))
                    .containsExactly(second, first);
        }
    }

    @Test
    void invalidTextsAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
            Map<String, String> detailByBody = Map.of(
                    "{}", "Comment content is required.",
                    "{\"content\":null}", "Comment content is required.",
                    text(""), "Comment content must not be blank.",
                    text(" \n\t "), "Comment content must not be blank.",
                    text("a\u0000b"), "Comment content must not contain control characters.",
                    text("a".repeat(2001)), "Comment content is too long.");
            long before = comments();

            for (Map.Entry<String, String> invalid : detailByBody.entrySet())
            {
                assertProblem(create(owner, place, invalid.getKey()), 400, INVALID_REQUEST, invalid.getValue());
            }

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * An existing comment of the thread is sent as the parent, so only the rejected property prevents a reply.
     */
    @Test
    void malformedBodiesAndForgedPropertiesAreRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
            long parentId = data.comment(place.threadId(), null, ownerId, "Parent", EARLIER);
            // The first entry is a request without any body.
            List<String> bodies = Arrays.asList(null, "null", "[]", "\"Sraz\"", "{\"content\":",
                    "{\"content\":[\"Sraz\"]}", "{\"content\":{}}",
                    "{\"content\":\"Sraz\",\"parentId\":" + parentId + "}",
                    "{\"content\":\"Sraz\",\"parentId\":null}",
                    "{\"content\":\"Sraz\",\"authorId\":1}",
                    "{\"content\":\"Sraz\",\"threadId\":1}",
                    "{\"content\":\"Sraz\",\"createdAt\":\"2026-12-20T17:05:00Z\"}",
                    "{\"content\":\"Sraz\",\"valid\":false}");
            long before = comments();

            for (String body : bodies)
            {
                HttpResponse<String> response = create(owner, place, body);

                assertProblem(response, 400, INVALID_REQUEST, "Request body is invalid.");
                assertThat(response.body()).doesNotContain("parentId", "authorId", "Sraz");
            }

            assertThat(comments()).isEqualTo(before);
        }
    }

    @Test
    void nonNumericThreadIsRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
            String path = place.commentsPath().replace("/threads/" + place.threadId(), "/threads/abc");
            long before = comments();

            assertProblem(http.send(owner, "POST", path, text("Sraz"), http.csrf(owner)), 400, INVALID_REQUEST,
                    "Identifiers must be numbers.");

            assertThat(comments()).isEqualTo(before);
        }
    }

    @Test
    void authenticationAndCsrfAreRequired() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient anonymous = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PUBLIC"), ownerId);
            long before = comments();

            assertThat(create(anonymous, place, text("Sraz")).statusCode()).isEqualTo(401);
            assertThat(http.send(anonymous, "POST", place.commentsPath(), text("Sraz"), null).statusCode())
                    .isEqualTo(403);
            assertThat(http.send(owner, "POST", place.commentsPath(), text("Sraz"), null).statusCode())
                    .isEqualTo(403);

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * The answer does not depend on whether the event and the thread exist or on the submitted text.
     */
    @Test
    void nonMembersLearnNothingAboutTheDiscussion() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient stranger = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            register(stranger, "stranger");
            Place publicPlace = place(createGroup(owner, "PUBLIC"), ownerId);
            Place privatePlace = place(createGroup(owner, "PRIVATE"), ownerId);
            long before = comments();

            for (String body : List.of(text("Sraz"), "{}"))
            {
                for (Place target : List.of(publicPlace, publicPlace.inThread(Long.MAX_VALUE),
                        publicPlace.atEvent(Long.MAX_VALUE)))
                {
                    assertProblem(create(stranger, target, body), 403, "Operation not allowed", CONTRIBUTION_DENIED);
                }
                for (Place target : List.of(privatePlace, privatePlace.inThread(Long.MAX_VALUE),
                        privatePlace.atEvent(Long.MAX_VALUE)))
                {
                    assertProblem(create(stranger, target, body), 404, "Group not found", "Group not found.");
                }
            }

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * The membership ends between two requests of the same session, as if a form had been left open.
     */
    @Test
    void formerMemberCannotCommentButTheirCommentsStay() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient();
             HttpClient member = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long memberId = data.userId(register(member, "member"));
            Place publicPlace = place(createGroup(owner, "PUBLIC"), ownerId);
            Place privatePlace = place(createGroup(owner, "PRIVATE"), ownerId);
            data.addMembership(publicPlace.groupId(), memberId, "MEMBER");
            data.addMembership(privatePlace.groupId(), memberId, "MEMBER");
            createdId(create(member, publicPlace, text("Sraz")));
            createdId(create(member, privatePlace, text("Sraz")));

            data.endMembership(publicPlace.groupId(), memberId);
            data.endMembership(privatePlace.groupId(), memberId);
            long before = comments();

            assertProblem(create(member, publicPlace, text("Sraz")), 403, "Operation not allowed",
                    CONTRIBUTION_DENIED);
            assertProblem(create(member, privatePlace, text("Sraz")), 404, "Group not found", "Group not found.");
            assertThat(comments()).isEqualTo(before);
            assertThat(listed(owner, privatePlace).get(0).get("author").get("id").asLong()).isEqualTo(memberId);
        }
    }

    @Test
    void inactiveMemberIsRejected() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            Place place = place(createGroup(owner, "PRIVATE"), ownerId);
            jdbcTemplate.update("UPDATE T_USER SET STATE = 'BLOCKED' WHERE ID = ?", ownerId);
            long before = comments();

            // The security filter rejects a blocked session before the controller and writes its own detail.
            HttpResponse<String> response = create(owner, place, text("Sraz"));

            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(http.json(response).get("title").asString()).isEqualTo("User account not active");
            assertThat(comments()).isEqualTo(before);
        }
    }

    @Test
    void invalidGroupAndEventAreNotFound() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            Place invalidGroup = place(createGroup(owner, "PRIVATE"), ownerId);
            Place invalidEvent = place(groupId, ownerId);
            Place foreignEvent = place(createGroup(owner, "PRIVATE"), ownerId);
            jdbcTemplate.update("UPDATE T_GROUP SET VALID = FALSE WHERE ID = ?", invalidGroup.groupId());
            jdbcTemplate.update("UPDATE T_EVENT SET VALID = FALSE WHERE ID = ?", invalidEvent.eventId());
            long before = comments();

            assertProblem(create(owner, invalidGroup, text("Sraz")), 404, "Group not found", "Group not found.");
            for (Place target : List.of(invalidEvent, foreignEvent.inGroup(groupId)))
            {
                assertProblem(create(owner, target, text("Sraz")), 404, "Event not found", "Event not found.");
            }

            assertThat(comments()).isEqualTo(before);
        }
    }

    /**
     * The caller may contribute to every one of these discussions, so only the place of the thread decides.
     */
    @Test
    void threadMustBelongToTheDiscussionOfTheEvent() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");
            Place place = place(groupId, ownerId);
            long threadOfOtherEvent = place(groupId, ownerId).threadId();
            long threadOfOtherGroup = place(createGroup(owner, "PRIVATE"), ownerId).threadId();
            long threadOfTheGroup = data.thread(data.groupDiscussion(groupId, ownerId), ownerId, "Group", EARLIER);
            long invalidThread = data.thread(place.discussionId(), ownerId, "Invalid", EARLIER);
            jdbcTemplate.update("UPDATE T_DISCUSSION_THREAD SET VALID = FALSE WHERE ID = ?", invalidThread);
            Place invalidDiscussion = place(groupId, ownerId);
            jdbcTemplate.update("UPDATE T_DISCUSSION SET VALID = FALSE WHERE ID = ?",
                    invalidDiscussion.discussionId());
            Place withoutDiscussion = place.atEvent(data.event(groupId, ownerId, "Training"));
            createdId(create(owner, place, text("Sraz")));
            long before = comments();

            for (Place target : List.of(place.inThread(threadOfOtherEvent), place.inThread(threadOfOtherGroup),
                    place.inThread(threadOfTheGroup), place.inThread(invalidThread), place.inThread(Long.MAX_VALUE),
                    invalidDiscussion, withoutDiscussion))
            {
                assertProblem(create(owner, target, text("Sraz")), 404, "Thread not found", "Thread not found.");
                assertProblem(create(owner, target, text(" ")), 400, INVALID_REQUEST,
                        "Comment content must not be blank.");
            }

            assertThat(comments()).isEqualTo(before);
        }
    }

    @Test
    void cancelledAndCompletedEventsAcceptComments() throws Exception
    {
        try (HttpClient owner = HttpTestSupport.newClient())
        {
            long ownerId = data.userId(register(owner, "owner"));
            long groupId = createGroup(owner, "PRIVATE");

            for (String status : List.of("CANCELLED", "COMPLETED"))
            {
                Place place = place(groupId, ownerId);
                jdbcTemplate.update("UPDATE T_EVENT SET STATUS = ? WHERE ID = ?", status, place.eventId());

                createdId(create(owner, place, text("Sraz")));

                assertThat(jdbcTemplate.queryForObject("SELECT STATUS FROM T_EVENT WHERE ID = ?", String.class,
                        place.eventId())).isEqualTo(status);
            }
        }
    }

    private String register(HttpClient client, String prefix) throws Exception
    {
        String login = HttpTestSupport.uniqueLogin(prefix);
        http.registerAndLogin(client, login);

        return login;
    }

    private long createGroup(HttpClient owner, String visibility) throws Exception
    {
        return createdId(http.send(owner, "POST", "/api/v1/groups",
                "{\"name\":\"Florbal\",\"visibility\":\"" + visibility + "\"}", http.csrf(owner)));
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

    private String text(String content)
    {
        return mapper.writeValueAsString(Collections.singletonMap("content", content));
    }

    private HttpResponse<String> create(HttpClient client, Place place, @Nullable String body) throws Exception
    {
        return http.send(client, "POST", place.commentsPath(), body, http.csrf(client));
    }

    private long createdId(HttpResponse<String> response)
    {
        assertThat(response.statusCode()).isEqualTo(201);

        return http.json(response).get("id").asLong();
    }

    private JsonNode listed(HttpClient client, Place place) throws Exception
    {
        HttpResponse<String> response = http.get(client, place.commentsPath());
        assertThat(response.statusCode()).isEqualTo(200);

        return http.json(response).get("content");
    }

    private void assertProblem(HttpResponse<String> response, int status, String title, String detail)
    {
        assertThat(response.statusCode()).isEqualTo(status);
        JsonNode problem = http.json(response);
        assertThat(problem.get("title").asString()).isEqualTo(title);
        assertThat(problem.get("detail").asString()).isEqualTo(detail);
    }

    private long comments()
    {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_DISCUSSION_COMMENT", Long.class);

        return count == null ? 0 : count;
    }

    /**
     * Identifiers in the URL of a thread; the copies replace one of them to point elsewhere.
     */
    private record Place(long groupId, long eventId, long discussionId, long threadId)
    {
        private Place inGroup(long otherGroupId)
        {
            return new Place(otherGroupId, eventId, discussionId, threadId);
        }

        private Place atEvent(long otherEventId)
        {
            return new Place(groupId, otherEventId, discussionId, threadId);
        }

        private Place inThread(long otherThreadId)
        {
            return new Place(groupId, eventId, discussionId, otherThreadId);
        }

        private String commentsPath()
        {
            return "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion/threads/" + threadId
                    + "/comments";
        }
    }
}
