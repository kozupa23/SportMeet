package cz.osu.sportmeet.discussion.persistence.entity;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.persistence.DataInfo;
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
