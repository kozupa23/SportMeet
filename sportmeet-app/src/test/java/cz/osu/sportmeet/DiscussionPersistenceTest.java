package cz.osu.sportmeet;

import cz.osu.sportmeet.discussion.persistence.entity.Discussion;
import cz.osu.sportmeet.discussion.persistence.entity.DiscussionComment;
import cz.osu.sportmeet.discussion.persistence.entity.DiscussionThread;
import cz.osu.sportmeet.discussion.persistence.repository.DiscussionCommentRepository;
import cz.osu.sportmeet.discussion.persistence.repository.DiscussionRepository;
import cz.osu.sportmeet.discussion.persistence.repository.DiscussionThreadRepository;
import cz.osu.sportmeet.group.domain.GroupVisibility;
import cz.osu.sportmeet.group.persistence.entity.Group;
import cz.osu.sportmeet.group.persistence.repository.GroupRepository;
import cz.osu.sportmeet.support.DiscussionTestData;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies the discussion entities and table rules against the H2 test schema managed by Flyway.
 * The partial unique indexes (one discussion per event or group) exist only in PostgreSQL
 * and therefore cannot be verified here.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DiscussionPersistenceTest
{
    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-12-20T18:00:00Z");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private GroupRepository groupRepository;

    @Autowired
    private DiscussionRepository discussionRepository;

    @Autowired
    private DiscussionThreadRepository threadRepository;

    @Autowired
    private DiscussionCommentRepository commentRepository;

    private DiscussionTestData data;
    private long authorId;
    private long groupId;
    private long eventId;

    /**
     * Creates an author, a group and its event.
     */
    @BeforeEach
    void createOwners()
    {
        data = new DiscussionTestData(jdbcTemplate);
        authorId = data.user("Author");
        groupId = groupRepository.saveAndFlush(Group.create("Florbal Ostrava", null,
                GroupVisibility.PRIVATE, authorId, CREATED_AT)).getId();
        eventId = data.event(groupId, authorId, "Training");
    }

    /**
     * Verifies the mapping of a discussion, its thread, a comment and a reply.
     */
    @Test
    void mapsDiscussionThreadAndReply()
    {
        long discussionId = data.eventDiscussion(eventId, authorId);
        long threadId = data.thread(discussionId, authorId, "Who brings the ball?", CREATED_AT);
        long commentId = data.comment(threadId, null, authorId, "I can", CREATED_AT.plusMinutes(1));
        long replyId = data.comment(threadId, commentId, authorId, "Thanks", CREATED_AT.plusMinutes(2));

        Discussion discussion = discussionRepository.findById(discussionId).orElseThrow();
        assertThat(discussion.getEventId()).isEqualTo(eventId);
        assertThat(discussion.getGroupId()).isNull();
        assertThat(discussion.isValid()).isTrue();

        DiscussionThread thread = threadRepository.findById(threadId).orElseThrow();
        assertThat(thread.getDiscussionId()).isEqualTo(discussionId);
        assertThat(thread.getAuthorId()).isEqualTo(authorId);
        assertThat(thread.getTitle()).isEqualTo("Who brings the ball?");
        assertThat(thread.isValid()).isTrue();
        assertThat(thread.getDataInfo().getCreated()).isEqualTo(CREATED_AT);

        DiscussionComment comment = commentRepository.findById(commentId).orElseThrow();
        assertThat(comment.getThreadId()).isEqualTo(threadId);
        assertThat(comment.getParentId()).isNull();
        assertThat(comment.getContent()).isEqualTo("I can");

        DiscussionComment reply = commentRepository.findById(replyId).orElseThrow();
        assertThat(reply.getParentId()).isEqualTo(commentId);
        assertThat(reply.getAuthorId()).isEqualTo(authorId);
        assertThat(reply.getContent()).isEqualTo("Thanks");
        assertThat(reply.isValid()).isTrue();
        assertThat(reply.getDataInfo().getCreated()).isEqualTo(CREATED_AT.plusMinutes(2));
    }

    /**
     * A discussion belongs either to a group or to an event, never to both or neither.
     */
    @Test
    void discussionBelongsToExactlyOneOwner()
    {
        String insert = "INSERT INTO T_DISCUSSION (GROUP_ID, EVENT_ID, CREATED_AT, CREATED_BY_OBJECT_ID, "
                + "CREATED_BY_OBJECT_TYPE, VERSION) VALUES (?, ?, CURRENT_TIMESTAMP, ?, 'USER', 0)";

        assertThatThrownBy(() -> jdbcTemplate.update(insert, null, null, authorId))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update(insert, groupId, eventId, authorId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * A reply cannot point to a comment of another thread.
     */
    @Test
    void replyMustStayInTheThreadOfItsParent()
    {
        long discussionId = data.groupDiscussion(groupId, authorId);
        long firstThreadId = data.thread(discussionId, authorId, "First", CREATED_AT);
        long secondThreadId = data.thread(discussionId, authorId, "Second", CREATED_AT);
        long parentId = data.comment(firstThreadId, null, authorId, "Parent", CREATED_AT);

        assertThatThrownBy(() -> data.comment(secondThreadId, parentId, authorId, "Reply", CREATED_AT))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * Thread titles and comment texts must not be blank.
     */
    @Test
    void blankTitleAndBlankCommentAreRejected()
    {
        long discussionId = data.eventDiscussion(eventId, authorId);
        long threadId = data.thread(discussionId, authorId, "Title", CREATED_AT);

        assertThatThrownBy(() -> data.thread(discussionId, authorId, "   ", CREATED_AT))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> data.comment(threadId, null, authorId, "   ", CREATED_AT))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
