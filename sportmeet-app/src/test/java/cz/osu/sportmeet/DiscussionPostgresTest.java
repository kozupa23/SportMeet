package cz.osu.sportmeet;

import cz.osu.sportmeet.discussion.application.DiscussionFacade;
import cz.osu.sportmeet.discussion.application.dto.CommentPage;
import cz.osu.sportmeet.discussion.application.dto.CommentView;
import cz.osu.sportmeet.group.domain.GroupVisibility;
import cz.osu.sportmeet.group.persistence.entity.Group;
import cz.osu.sportmeet.group.persistence.repository.GroupRepository;
import cz.osu.sportmeet.support.DiscussionTestData;
import cz.osu.sportmeet.support.HttpTestSupport;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies the discussion rules and reading against a real PostgreSQL started by Testcontainers, including the
 * partial unique indexes H2 cannot create. Skipped when Docker is not available.
 * The class is deliberately not transactional: PostgreSQL rejects further statements of a transaction after a
 * constraint violation, and HTTP requests must see committed data.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class DiscussionPostgresTest
{
    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-12-20T18:00:00.123456Z");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    @LocalServerPort
    private int port;

    @Autowired
    private JsonMapper mapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private GroupRepository groupRepository;

    @Autowired
    private DiscussionFacade discussionFacade;

    private DiscussionTestData data;
    private long authorId;
    private long groupId;
    private long eventId;

    /**
     * Creates an author, a group owned by the author and its event. Every test gets its own.
     */
    @BeforeEach
    void createOwners()
    {
        data = new DiscussionTestData(jdbcTemplate);
        authorId = data.user("Author");
        groupId = groupRepository.saveAndFlush(Group.create("Florbal Ostrava", null,
                GroupVisibility.PRIVATE, authorId, CREATED_AT)).getId();
        data.addMembership(groupId, authorId, "OWNER");
        eventId = data.event(groupId, authorId, "Training");
    }

    /**
     * Guards that the test profile did not put H2 in place and that Flyway chose the PostgreSQL migrations.
     */
    @Test
    void runsAgainstPostgresWithVendorMigration()
    {
        String product = jdbcTemplate.execute(
                (ConnectionCallback<String>) connection -> connection.getMetaData().getDatabaseProductName());
        List<String> indexes = jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE tablename = 't_discussion'", String.class);

        assertThat(product).isEqualTo("PostgreSQL");
        assertThat(indexes).contains("uq_t_discussion_event", "uq_t_discussion_group");
    }

    /**
     * An event or a group has at most one valid discussion; an invalidated one does not count.
     */
    @Test
    void eventAndGroupHaveAtMostOneValidDiscussion()
    {
        long eventDiscussionId = data.eventDiscussion(eventId, authorId);
        long groupDiscussionId = data.groupDiscussion(groupId, authorId);

        assertThatThrownBy(() -> data.eventDiscussion(eventId, authorId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_t_discussion_event");
        assertThatThrownBy(() -> data.groupDiscussion(groupId, authorId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_t_discussion_group");

        invalidateDiscussion(eventDiscussionId);
        invalidateDiscussion(groupDiscussionId);

        assertThat(data.eventDiscussion(eventId, authorId)).isNotEqualTo(eventDiscussionId);
        assertThat(data.groupDiscussion(groupId, authorId)).isNotEqualTo(groupDiscussionId);
    }

    /**
     * A discussion has exactly one owner and a reply stays in the thread of its parent.
     */
    @Test
    void ownerAndParentRulesAreEnforced()
    {
        String insert = "INSERT INTO T_DISCUSSION (GROUP_ID, EVENT_ID, CREATED_AT, CREATED_BY_OBJECT_ID, "
                + "CREATED_BY_OBJECT_TYPE, VERSION) VALUES (?, ?, CURRENT_TIMESTAMP, ?, 'USER', 0)";

        assertThatThrownBy(() -> jdbcTemplate.update(insert, null, null, authorId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_t_discussion_owner");
        assertThatThrownBy(() -> jdbcTemplate.update(insert, groupId, eventId, authorId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_t_discussion_owner");

        long discussionId = data.eventDiscussion(eventId, authorId);
        long firstThreadId = data.thread(discussionId, authorId, "First", CREATED_AT);
        long secondThreadId = data.thread(discussionId, authorId, "Second", CREATED_AT);
        long parentId = data.comment(firstThreadId, null, authorId, "Parent", CREATED_AT);

        assertThatThrownBy(() -> data.comment(secondThreadId, parentId, authorId, "Reply", CREATED_AT))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_t_discussion_comment_parent");
    }

    /**
     * Comments created at the same microsecond are paged by identifier without gaps or repetitions.
     */
    @Test
    void cursorPagingWorksForEqualTimestamps()
    {
        long discussionId = data.eventDiscussion(eventId, authorId);
        long threadId = data.thread(discussionId, authorId, "Thread", CREATED_AT);
        List<Long> newestFirst = new ArrayList<>();
        for (int i = 0; i < 5; i++)
        {
            newestFirst.addFirst(data.comment(threadId, null, authorId, "Comment " + i, CREATED_AT));
        }
        String login = jdbcTemplate.queryForObject("SELECT LOGIN FROM T_USER WHERE ID = ?", String.class, authorId);

        CommentPage first = comments(login, threadId, null);
        CommentPage second = comments(login, threadId, first.nextCursor());
        CommentPage third = comments(login, threadId, second.nextCursor());

        assertThat(ids(first)).containsExactlyElementsOf(newestFirst.subList(0, 2));
        assertThat(ids(second)).containsExactlyElementsOf(newestFirst.subList(2, 4));
        assertThat(ids(third)).containsExactlyElementsOf(newestFirst.subList(4, 5));
        assertThat(third.nextCursor()).isNull();
    }

    /**
     * Times stored with another offset are returned in UTC.
     */
    @Test
    void httpResponseUsesUtc() throws Exception
    {
        HttpTestSupport http = new HttpTestSupport(port, mapper);
        try (HttpClient member = HttpTestSupport.newClient())
        {
            String login = HttpTestSupport.uniqueLogin("member");
            http.registerAndLogin(member, login);
            data.addMembership(groupId, data.userId(login), "MEMBER");
            OffsetDateTime createdAt = OffsetDateTime.parse("2026-12-20T18:05:00+01:00");
            long discussionId = data.eventDiscussion(eventId, authorId);
            long threadId = data.thread(discussionId, authorId, "Thread", createdAt);
            data.comment(threadId, null, authorId, "Comment", createdAt);
            String discussionPath = "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion";

            JsonNode thread = ok(http, member, discussionPath).get("threads").get("content").get(0);
            JsonNode comment = ok(http, member, discussionPath + "/threads/" + threadId + "/comments")
                    .get("content").get(0);

            assertThat(thread.get("createdAt").asString()).isEqualTo("2026-12-20T17:05:00Z");
            assertThat(comment.get("createdAt").asString()).isEqualTo("2026-12-20T17:05:00Z");
        }
    }

    private void invalidateDiscussion(long discussionId)
    {
        jdbcTemplate.update("UPDATE T_DISCUSSION SET VALID = FALSE WHERE ID = ?", discussionId);
    }

    private CommentPage comments(String login, long threadId, @Nullable String cursor)
    {
        return discussionFacade.listComments(login, groupId, eventId, threadId, null, cursor, 2);
    }

    private static List<Long> ids(CommentPage page)
    {
        return page.content().stream().map(CommentView::id).toList();
    }

    private static JsonNode ok(HttpTestSupport http, HttpClient client, String path) throws Exception
    {
        HttpResponse<String> response = http.get(client, path);
        assertThat(response.statusCode()).isEqualTo(200);

        return http.json(response);
    }
}
