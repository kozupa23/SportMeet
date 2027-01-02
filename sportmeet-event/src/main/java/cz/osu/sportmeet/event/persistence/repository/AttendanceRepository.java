package cz.osu.sportmeet.event.persistence.repository;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import cz.osu.sportmeet.event.domain.AttendanceResponse;
import cz.osu.sportmeet.event.persistence.entity.Attendance;
import cz.osu.sportmeet.event.persistence.entity.AttendanceId;
import org.jspecify.annotations.NullMarked;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Persistence of current attendance responses.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public interface AttendanceRepository extends JpaRepository<Attendance, AttendanceId>
{
    /** Counts valid responses by event for a page of events. */
    @Query("""
            select a.id.eventId as eventId, count(a) as total from Attendance a
            where a.valid = true and a.response = :response and a.id.eventId in :eventIds group by a.id.eventId
            """)
    List<AttendanceCount> countForEvents(@Param("eventIds") List<Long> eventIds,
            @Param("response") AttendanceResponse response);

    /** Loads the current user's valid responses for a page. */
    List<Attendance> findByIdEventIdInAndIdUserIdAndValidTrue(List<Long> eventIds, Long userId);

    /** Aggregate projection for a single event. */
    interface AttendanceCount
    {
        /** @return event identifier */
        Long getEventId();
        /** @return number of responses */
        long getTotal();
    }

    /**
     * Counts valid responses of the specified kind for one occurrence.
     */
    long countByIdEventIdAndValidTrueAndResponse(Long eventId, AttendanceResponse response);

    /**
     * Loads valid responses for one occurrence in a single query.
     */
    List<Attendance> findByIdEventIdAndValidTrue(Long eventId);
}
