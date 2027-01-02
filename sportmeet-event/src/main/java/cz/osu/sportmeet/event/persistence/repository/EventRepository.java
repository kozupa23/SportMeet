package cz.osu.sportmeet.event.persistence.repository;

import cz.osu.sportmeet.event.domain.EventStatus;
import cz.osu.sportmeet.event.persistence.entity.Event;
import jakarta.persistence.LockModeType;
import org.jspecify.annotations.NullMarked;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Persistence operations owned by the event module.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public interface EventRepository extends JpaRepository<Event, Long>, JpaSpecificationExecutor<Event>
{

    /**
     * Finds a valid event in the specified group.
     *
     * @param id      event identifier
     * @param groupId group identifier
     * @return matching event or empty if unavailable
     */
    Optional<Event> findByIdAndGroupIdAndValidTrue(Long id, Long groupId);

    /**
     * Locks a valid occurrence for attendance changes.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Event> findForAttendanceByIdAndGroupIdAndValidTrue(Long id, Long groupId);

    /**
     * Locks future occurrences in a deterministic order for membership cleanup.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Event> findByGroupIdAndValidTrueAndStatusAndStartsAtAfterOrderById(Long groupId, EventStatus status, OffsetDateTime time);
}
