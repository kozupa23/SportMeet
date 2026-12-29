package cz.osu.sportmeet.discussion.persistence.entity;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.persistence.DataInfo;
import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import cz.osu.sportmeet.common.persistence.MainDatabaseEntity;
import cz.osu.sportmeet.discussion.persistence.schema.DiscussionThreadSchema;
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
 * Titled thread of a discussion.
 * Discussion and author are stored as identifiers.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = DiscussionThreadSchema.TABLE_NAME)
public class DiscussionThread implements MainDatabaseEntity
{
    public static final int TITLE_MAX_LENGTH = 150;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = DiscussionThreadSchema.ID, nullable = false, updatable = false)
    @Getter(AccessLevel.NONE)
    private @Nullable Long id;

    @Column(name = DiscussionThreadSchema.DISCUSSION_ID, nullable = false, updatable = false)
    private Long discussionId;

    @Column(name = DiscussionThreadSchema.AUTHOR_ID, nullable = false, updatable = false)
    private Long authorId;

    @Column(name = DiscussionThreadSchema.TITLE, nullable = false, length = TITLE_MAX_LENGTH)
    private String title;

    @Column(name = DiscussionThreadSchema.VALID, nullable = false)
    private boolean valid;

    @Embedded
    private DataInfo dataInfo;

    @Version
    @Column(name = DiscussionThreadSchema.VERSION, nullable = false)
    private @Nullable Long version;

    /**
     * Creates a valid thread of a discussion.
     * The title must already satisfy the user rules; only programming errors are checked here.
     *
     * @param discussionId discussion the thread belongs to
     * @param authorId     identifier of the user who created the thread
     * @param title        normalized thread title
     * @param createdAt    creation time
     * @return new, not yet persisted thread
     * @author Radek Smiga
     * @since 0.1.0
     */
    public static DiscussionThread create(Long discussionId, Long authorId, String title, OffsetDateTime createdAt)
    {
        Preconditions.checkNotNull(discussionId, "discussionId must not be null");
        Preconditions.checkNotNull(authorId, "authorId must not be null");
        Preconditions.checkNotNull(title, "title must not be null");
        Preconditions.checkArgument(!title.isEmpty() && title.length() <= TITLE_MAX_LENGTH, "title must be valid");
        Preconditions.checkNotNull(createdAt, "createdAt must not be null");

        DiscussionThread thread = new DiscussionThread();
        thread.discussionId = discussionId;
        thread.authorId = authorId;
        thread.title = title;
        thread.valid = true;
        thread.dataInfo = DataInfo.forCreation(createdAt, authorId, DataInfoObjectType.USER);

        return thread;
    }

    /**
     * Returns the generated thread identifier.
     *
     * @return persisted identifier
     * @throws IllegalStateException when the thread is not persisted
     */
    @Override
    public Long getId()
    {
        Preconditions.checkState(id != null, "DiscussionThread ID has not been generated yet");

        return id;
    }
}
