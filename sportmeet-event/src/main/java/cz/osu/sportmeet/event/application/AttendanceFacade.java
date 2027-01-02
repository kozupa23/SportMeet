package cz.osu.sportmeet.event.application;

import cz.osu.sportmeet.event.application.dto.AttendanceOverview;
import cz.osu.sportmeet.event.application.dto.AttendanceUpdate;
import cz.osu.sportmeet.event.domain.AttendanceResponse;
import org.jspecify.annotations.NullMarked;

/**
 * Application contract for attendance at individual occurrences.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public interface AttendanceFacade
{
    /**
     * Reads authorized attendance.
     *
     * @param login   actor
     * @param groupId group
     * @param eventId occurrence
     * @return overview
     */
    AttendanceOverview getAttendance(String login, Long groupId, Long eventId);

    /**
     * Records the actor's decision.
     *
     * @param login    actor
     * @param groupId  group
     * @param eventId  occurrence
     * @param response decision
     * @return current response
     */
    AttendanceUpdate respond(String login, Long groupId, Long eventId, AttendanceResponse response);
}
