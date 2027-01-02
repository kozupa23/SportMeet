package cz.osu.sportmeet.event.application.validation;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.application.exception.AttendanceConflictException;
import cz.osu.sportmeet.event.domain.EventStatus;
import cz.osu.sportmeet.event.persistence.entity.Event;
import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;

/**
 * Validates the state, deadline and capacity of an occurrence.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Component
public class AttendanceValidator
{
    /**
     * Checks whether responses may be changed.
     *
     * @param event occurrence
     * @param now   server time
     */
    public void validateOpen(Event event, OffsetDateTime now)
    {
        Preconditions.checkNotNull(event, "event must not be null");
        Preconditions.checkNotNull(now, "now must not be null");
        if (event.getStatus() != EventStatus.PLANNED)
        {
            throw new AttendanceConflictException("ATTENDANCE_EVENT_STATE", "Event is not planned: " + event.getStatus());
        }
        if (!now.isBefore(event.getRegistrationDeadline()))
        {
            throw new AttendanceConflictException("ATTENDANCE_DEADLINE_PASSED", "Registration deadline has passed.");
        }
    }

    /**
     * Checks capacity for a new GOING response.
     *
     * @param event occurrence
     * @param count current occupancy
     */
    public void validateCapacity(Event event, long count)
    {
        Preconditions.checkNotNull(event, "event must not be null");
        Integer limit = event.getCapacityLimit();
        if (limit != null && count >= limit)
        {
            throw new AttendanceConflictException("ATTENDANCE_CAPACITY_EXCEEDED", "Event capacity is exhausted.");
        }
    }
}
