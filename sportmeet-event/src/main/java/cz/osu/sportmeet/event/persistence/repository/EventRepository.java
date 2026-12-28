package cz.osu.sportmeet.event.persistence.repository;

import cz.osu.sportmeet.event.persistence.entity.Event;
import org.jspecify.annotations.NullMarked;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Persistence operations owned by the event module.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public interface EventRepository extends JpaRepository<Event, Long>
{
    /**
     * Finds a technically valid event belonging to the given group.
     *
     * @param id      event identifier
     * @param groupId group identifier
     * @return the event, or empty if it does not exist, is invalid or belongs to another group
     * @author Radek Smiga
     * @since 0.1.0
     */
    Optional<Event> findByIdAndGroupIdAndValidTrue(Long id, Long groupId);
}
