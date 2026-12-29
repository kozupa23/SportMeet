package cz.osu.sportmeet.discussion.persistence.repository;

import cz.osu.sportmeet.discussion.persistence.entity.DiscussionComment;
import jakarta.persistence.LockModeType;
import org.jspecify.annotations.NullMarked;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Persistence operations on discussion comments.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public interface DiscussionCommentRepository extends JpaRepository<DiscussionComment, Long>
{
    /**
     * Checks that a valid comment belongs to a thread.
     *
     * @param id       comment identifier
     * @param threadId thread identifier
     * @return true if the thread contains such a valid comment
     */
    boolean existsByIdAndThreadIdAndValidTrue(Long id, Long threadId);

    /**
     * Finds a valid comment of a thread and keeps it from being changed until the end of the transaction, so that
     * it cannot be invalidated while a reply to it is being stored. The foreign key alone does not prevent that.
     * The lock is shared: several replies to the same comment do not wait for each other.
     *
     * @param id       comment identifier
     * @param threadId thread identifier
     * @return the locked comment, or empty if the thread contains no such valid comment
     * @author Radek Smiga
     * @since 0.1.0
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT c FROM DiscussionComment c WHERE c.id = :id AND c.threadId = :threadId AND c.valid = TRUE")
    Optional<DiscussionComment> findValidForReply(@Param("id") Long id, @Param("threadId") Long threadId);

    /**
     * Finds the valid top-level comments of a thread that are older than the given position, newest first.
     *
     * @param threadId  thread identifier
     * @param createdAt creation time of the position
     * @param commentId comment identifier of the position
     * @param limit     maximum number of comments
     * @return comments following the position
     */
    // Written as "<= and (< or <)" so that the leading condition can use the (…, CREATED_AT, ID) index.
    @Query("""
            SELECT c FROM DiscussionComment c
            WHERE c.threadId = :threadId AND c.parentId IS NULL AND c.valid = TRUE
              AND c.dataInfo.created <= :createdAt AND (c.dataInfo.created < :createdAt OR c.id < :commentId)
            ORDER BY c.dataInfo.created DESC, c.id DESC""")
    List<DiscussionComment> findRootsBefore(@Param("threadId") Long threadId,
                                            @Param("createdAt") OffsetDateTime createdAt,
                                            @Param("commentId") Long commentId,
                                            Limit limit);

    /**
     * Finds the valid direct replies of a comment that are older than the given position, newest first.
     *
     * @param threadId  thread identifier
     * @param parentId  identifier of the comment being replied to
     * @param createdAt creation time of the position
     * @param commentId comment identifier of the position
     * @param limit     maximum number of comments
     * @return replies following the position
     */
    @Query("""
            SELECT c FROM DiscussionComment c
            WHERE c.threadId = :threadId AND c.parentId = :parentId AND c.valid = TRUE
              AND c.dataInfo.created <= :createdAt AND (c.dataInfo.created < :createdAt OR c.id < :commentId)
            ORDER BY c.dataInfo.created DESC, c.id DESC""")
    List<DiscussionComment> findRepliesBefore(@Param("threadId") Long threadId,
                                              @Param("parentId") Long parentId,
                                              @Param("createdAt") OffsetDateTime createdAt,
                                              @Param("commentId") Long commentId,
                                              Limit limit);

    /**
     * Counts the valid direct replies of the given comments. Comments without replies are not returned.
     *
     * @param parentIds identifiers of the comments
     * @return reply counts
     */
    @Query("""
            SELECT new cz.osu.sportmeet.discussion.persistence.repository.ReplyCount(c.parentId, COUNT(c))
            FROM DiscussionComment c
            WHERE c.parentId IN :parentIds AND c.valid = TRUE
            GROUP BY c.parentId""")
    List<ReplyCount> countValidReplies(@Param("parentIds") Collection<Long> parentIds);
}
