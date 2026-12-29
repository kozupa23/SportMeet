package cz.osu.sportmeet.discussion.persistence.entity;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.persistence.DataInfo;
import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import cz.osu.sportmeet.common.persistence.MainDatabaseEntity;
import cz.osu.sportmeet.discussion.persistence.schema.DiscussionCommentSchema;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * Comment in a thread; a reply also refers to its parent comment of the same thread.
 * Thread, parent and author are stored as identifiers.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = DiscussionCommentSchema.TABLE_NAME)
public class DiscussionComment implements MainDatabaseEntity
{
    public static final int CONTENT_MAX_LENGTH = 2000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = DiscussionCommentSchema.ID, nullable = false, updatable = false)
    @Getter(AccessLevel.NONE)
    private @Nullable Long id;

    @Column(name = DiscussionCommentSchema.THREAD_ID, nullable = false, updatable = false)
    private Long threadId;

    @Column(name = DiscussionCommentSchema.PARENT_ID, updatable = false)
    private @Nullable Long parentId;

    @Column(name = DiscussionCommentSchema.AUTHOR_ID, nullable = false, updatable = false)
    private Long authorId;

    @Column(name = DiscussionCommentSchema.CONTENT, nullable = false, length = CONTENT_MAX_LENGTH)
    private String content;

    @Column(name = DiscussionCommentSchema.VALID, nullable = false)
    private boolean valid;

    @Embedded
    private DataInfo dataInfo;

    @Version
    @Column(name = DiscussionCommentSchema.VERSION, nullable = false)
    private @Nullable Long version;

    /**
     * Creates a valid comment that does not reply to any other comment.
     * The text must already satisfy the user rules; only programming errors are checked here.
     *
     * @param threadId  thread the comment belongs to
     * @param authorId  identifier of the user who wrote the comment
     * @param content   normalized comment text
     * @param createdAt creation time
     * @return new, not yet persisted comment without a parent
     * @author Radek Smiga
     * @since 0.1.0
     */
    public static DiscussionComment createTopLevel(Long threadId, Long authorId, String content,
                                                   OffsetDateTime createdAt)
    {
        return create(threadId, null, authorId, content, createdAt);
    }

    /**
     * Creates a valid reply to another comment, which may itself be a reply.
     * The thread is taken from the parent, so a reply can never belong to a different one.
     *
     * @param parent    persisted valid comment being replied to
     * @param authorId  identifier of the user who wrote the reply
     * @param content   normalized reply text
     * @param createdAt creation time
     * @return new, not yet persisted reply
     * @author Radek Smiga
     * @since 0.1.0
     */
    public static DiscussionComment createReply(DiscussionComment parent, Long authorId, String content,
                                                OffsetDateTime createdAt)
    {
        Preconditions.checkNotNull(parent, "parent must not be null");
        Preconditions.checkArgument(parent.isValid(), "parent must be valid");

        return create(parent.getThreadId(), parent.getId(), authorId, content, createdAt);
    }

    private static DiscussionComment create(Long threadId, @Nullable Long parentId, Long authorId, String content,
                                            OffsetDateTime createdAt)
    {
        Preconditions.checkNotNull(threadId, "threadId must not be null");
        Preconditions.checkNotNull(authorId, "authorId must not be null");
        Preconditions.checkNotNull(content, "content must not be null");
        Preconditions.checkArgument(!content.isEmpty() && content.length() <= CONTENT_MAX_LENGTH,
                "content must be valid");
        Preconditions.checkNotNull(createdAt, "createdAt must not be null");

        DiscussionComment comment = new DiscussionComment();
        comment.threadId = threadId;
        comment.parentId = parentId;
        comment.authorId = authorId;
        comment.content = content;
        comment.valid = true;
        comment.dataInfo = DataInfo.forCreation(createdAt, authorId, DataInfoObjectType.USER);

        return comment;
    }

    /**
     * Returns the generated comment identifier.
     *
     * @return persisted identifier
     * @throws IllegalStateException when the comment is not persisted
     */
    @Override
    public Long getId()
    {
        Preconditions.checkState(id != null, "DiscussionComment ID has not been generated yet");

        return id;
    }
}
