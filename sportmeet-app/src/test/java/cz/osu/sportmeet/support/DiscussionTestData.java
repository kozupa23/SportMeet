package cz.osu.sportmeet.support;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

import java.sql.PreparedStatement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Inserts discussion test data directly through SQL, because the tests need exact times, invalidated records and
 * comments.
 * Works against both H2 and PostgreSQL.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public class DiscussionTestData
{
    private final JdbcTemplate jdbc;

    /**
     * Creates the helper.
     *
     * @param jdbc template of the tested database
     */
    public DiscussionTestData(JdbcTemplate jdbc)
    {
        this.jdbc = Preconditions.checkNotNull(jdbc, "jdbc must not be null");
    }

    /**
     * Finds an existing account.
     *
     * @param login login of the account
     * @return user identifier
     */
    public long userId(String login)
    {
        Long id = jdbc.queryForObject("SELECT ID FROM T_USER WHERE LOGIN = ?", Long.class, login);

        return Preconditions.checkNotNull(id, "user not found");
    }

    /**
     * Inserts an active account with a random login.
     *
     * @param displayName displayed name
     * @return user identifier
     */
    public long user(String displayName)
    {
        String login = "u" + UUID.randomUUID().toString().replace("-", "");

        return insert("INSERT INTO T_USER (LOGIN, DISPLAY_NAME, EMAIL, PASSWORD_HASH, STATE, VALID, CREATED_AT, "
                        + "CREATED_BY_OBJECT_TYPE, VERSION) "
                        + "VALUES (?, ?, ?, 'encoded-test-password', 'ACTIVE', TRUE, CURRENT_TIMESTAMP, 'SYSTEM', 0)",
                login, displayName, login + "@example.com");
    }

    /**
     * Inserts an active group membership.
     *
     * @param groupId group identifier
     * @param userId  member identifier
     * @param role    membership role
     */
    public void addMembership(long groupId, long userId, String role)
    {
        jdbc.update("INSERT INTO T_GROUP_MEMBERSHIP (GROUP_ID, USER_ID, ROLE, STATUS, CREATED_AT, "
                        + "CREATED_BY_OBJECT_ID, CREATED_BY_OBJECT_TYPE, VERSION) VALUES (?, ?, ?, 'ACTIVE', ?, ?, 'USER', 0)",
                groupId, userId, role, OffsetDateTime.now(ZoneOffset.UTC).minusDays(1), userId);
    }

    /**
     * Ends the user's active membership in the group.
     *
     * @param groupId group identifier
     * @param userId  member identifier
     */
    public void endMembership(long groupId, long userId)
    {
        jdbc.update("UPDATE T_GROUP_MEMBERSHIP SET STATUS = 'ENDED', ENDED_AT = CURRENT_TIMESTAMP "
                + "WHERE GROUP_ID = ? AND USER_ID = ? AND STATUS = 'ACTIVE'", groupId, userId);
    }

    /**
     * Inserts a valid planned event starting in three days.
     * No application event is published for it, so it has no discussion.
     *
     * @param groupId  organizing group
     * @param authorId event author
     * @param title    event title
     * @return event identifier
     */
    public long event(long groupId, long authorId, String title)
    {
        OffsetDateTime startsAt = OffsetDateTime.now(ZoneOffset.UTC).plusDays(3);

        return insert("INSERT INTO T_EVENT (GROUP_ID, AUTHOR_ID, TITLE, PLACE, STARTS_AT, ENDS_AT, "
                        + "REGISTRATION_DEADLINE, STATUS, CREATED_AT, CREATED_BY_OBJECT_ID, CREATED_BY_OBJECT_TYPE, "
                        + "VERSION) VALUES (?, ?, ?, 'Test hall', ?, ?, ?, 'PLANNED', CURRENT_TIMESTAMP, ?, 'USER', 0)",
                groupId, authorId, title, startsAt, startsAt.plusHours(2), startsAt.minusDays(1), authorId);
    }

    /**
     * Inserts the discussion of an event.
     *
     * @param eventId   owning event
     * @param creatorId creator identifier
     * @return discussion identifier
     */
    public long eventDiscussion(long eventId, long creatorId)
    {
        return insert("INSERT INTO T_DISCUSSION (EVENT_ID, CREATED_AT, CREATED_BY_OBJECT_ID, "
                + "CREATED_BY_OBJECT_TYPE, VERSION) VALUES (?, CURRENT_TIMESTAMP, ?, 'USER', 0)", eventId, creatorId);
    }

    /**
     * Finds the discussion the application created together with a group.
     *
     * @param groupId owning group
     * @return identifier of its only valid discussion
     * @author Radek Smiga
     * @since 0.1.0
     */
    public long discussionOfGroup(long groupId)
    {
        Long id = jdbc.queryForObject("SELECT ID FROM T_DISCUSSION WHERE GROUP_ID = ? AND VALID = TRUE", Long.class,
                groupId);

        return Preconditions.checkNotNull(id, "group has no valid discussion").longValue();
    }

    /**
     * Inserts the discussion of a group that was inserted directly, not founded through the application.
     *
     * @param groupId   owning group
     * @param creatorId creator identifier
     * @return discussion identifier
     */
    public long groupDiscussion(long groupId, long creatorId)
    {
        return insert("INSERT INTO T_DISCUSSION (GROUP_ID, CREATED_AT, CREATED_BY_OBJECT_ID, "
                + "CREATED_BY_OBJECT_TYPE, VERSION) VALUES (?, CURRENT_TIMESTAMP, ?, 'USER', 0)", groupId, creatorId);
    }

    /**
     * Inserts a discussion thread.
     *
     * @param discussionId owning discussion
     * @param authorId     thread author
     * @param title        thread title
     * @param createdAt    creation time
     * @return thread identifier
     */
    public long thread(long discussionId, long authorId, String title, OffsetDateTime createdAt)
    {
        return insert("INSERT INTO T_DISCUSSION_THREAD (DISCUSSION_ID, AUTHOR_ID, TITLE, CREATED_AT, "
                        + "CREATED_BY_OBJECT_ID, CREATED_BY_OBJECT_TYPE, VERSION) VALUES (?, ?, ?, ?, ?, 'USER', 0)",
                discussionId, authorId, title, createdAt, authorId);
    }

    /**
     * Inserts a comment or a reply.
     *
     * @param threadId  owning thread
     * @param parentId  comment being replied to; null for a top-level comment
     * @param authorId  comment author
     * @param content   comment text
     * @param createdAt creation time
     * @return comment identifier
     */
    public long comment(long threadId, @Nullable Long parentId, long authorId, String content,
                        OffsetDateTime createdAt)
    {
        return insert("INSERT INTO T_DISCUSSION_COMMENT (THREAD_ID, PARENT_ID, AUTHOR_ID, CONTENT, CREATED_AT, "
                        + "CREATED_BY_OBJECT_ID, CREATED_BY_OBJECT_TYPE, VERSION) VALUES (?, ?, ?, ?, ?, ?, 'USER', 0)",
                threadId, parentId, authorId, content, createdAt, authorId);
    }

    /**
     * Runs an insert and returns the generated identifier.
     */
    private long insert(String sql, @Nullable Object... values)
    {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection ->
        {
            PreparedStatement statement = connection.prepareStatement(sql, new String[]{"id"});
            for (int i = 0; i < values.length; i++)
            {
                statement.setObject(i + 1, values[i]);
            }
            return statement;
        }, keyHolder);

        return Preconditions.checkNotNull(keyHolder.getKey(), "no identifier generated").longValue();
    }
}
