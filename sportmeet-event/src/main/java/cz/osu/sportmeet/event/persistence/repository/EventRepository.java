package cz.osu.sportmeet.event.persistence.repository;

import cz.osu.sportmeet.event.persistence.entity.Event;
import org.jspecify.annotations.NullMarked;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence operations owned by the event module.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public interface EventRepository extends JpaRepository<Event, Long>
{
}
