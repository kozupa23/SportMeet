package cz.osu.sportmeet.event.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.domain.EventStatus;
import cz.osu.sportmeet.event.persistence.entity.Attendance;
import cz.osu.sportmeet.event.persistence.entity.AttendanceId;
import cz.osu.sportmeet.event.persistence.repository.AttendanceRepository;
import cz.osu.sportmeet.event.persistence.repository.EventRepository;
import cz.osu.sportmeet.group.api.lifecycle.GroupMembershipEnded;
import org.jspecify.annotations.NullMarked;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Invalidates future attendance atomically with membership termination.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Component
public class AttendanceMembershipListener
{
    private final EventRepository events;
    private final AttendanceRepository attendance;

    /**
     * Initializes persistence dependencies.
     */
    public AttendanceMembershipListener(EventRepository events, AttendanceRepository attendance)
    {
        this.events = Preconditions.checkNotNull(events, "events must not be null");
        this.attendance = Preconditions.checkNotNull(attendance, "attendance must not be null");
    }

    /**
     * Invalidates responses while holding the same occurrence locks as attendance writes.
     *
     * @param event membership termination
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(GroupMembershipEnded event)
    {
        Preconditions.checkNotNull(event, "event must not be null");
        for (var occurrence : events.findByGroupIdAndValidTrueAndStatusAndStartsAtAfterOrderById(
                event.groupId(), EventStatus.PLANNED, event.endedAt()))
        {
            attendance.findById(new AttendanceId(occurrence.getId(), event.userId()))
                    .filter(Attendance::isValid).ifPresent(Attendance::invalidate);
        }
    }
}
