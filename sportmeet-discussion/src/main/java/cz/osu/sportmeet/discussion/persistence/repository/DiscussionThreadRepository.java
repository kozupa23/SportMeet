package cz.osu.sportmeet.discussion.persistence.repository;

import cz.osu.sportmeet.discussion.persistence.entity.DiscussionThread;
import org.jspecify.annotations.NullMarked;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Persistence operations on discussion threads.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public interface DiscussionThreadRepository extends JpaRepository<DiscussionThread, Long>
{
    /**
     * Finds one page of the valid threads of a discussion.
     *
     * @param discussionId discussion identifier
     * @param pageable     requested page and ordering
     * @return page of threads
     */
    Page<DiscussionThread> findByDiscussionIdAndValidTrue(Long discussionId, Pageable pageable);

    /**
     * Finds a valid thread of a discussion.
     *
     * @param id           thread identifier
     * @param discussionId discussion identifier
     * @return the thread, if the discussion contains it and it is valid
     */
    Optional<DiscussionThread> findByIdAndDiscussionIdAndValidTrue(Long id, Long discussionId);
}
