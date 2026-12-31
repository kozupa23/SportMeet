package cz.osu.sportmeet.discussion.persistence.repository;

import cz.osu.sportmeet.discussion.persistence.entity.Discussion;
import org.jspecify.annotations.NullMarked;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Persistence operations on discussions.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public interface DiscussionRepository extends JpaRepository<Discussion, Long>
{
    /**
     * Finds the valid discussions of an event. More than one result means inconsistent data.
     *
     * @param eventId event identifier
     * @return valid discussions of the event
     */
    List<Discussion> findByEventIdAndGroupIdIsNullAndValidTrue(Long eventId);

    /**
     * Finds the valid discussions of a group. More than one result means inconsistent data.
     *
     * @param groupId group identifier
     * @return valid discussions of the group, without the discussions of its events
     * @author Radek Smiga
     * @since 0.1.0
     */
    List<Discussion> findByGroupIdAndEventIdIsNullAndValidTrue(Long groupId);
}
