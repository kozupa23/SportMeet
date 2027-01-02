package cz.osu.sportmeet.event.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.application.dto.AttendanceOverview;
import cz.osu.sportmeet.event.application.dto.AttendanceUpdate;
import cz.osu.sportmeet.event.application.dto.Participant;
import cz.osu.sportmeet.event.application.exception.EventNotFoundException;
import cz.osu.sportmeet.event.application.validation.AttendanceValidator;
import cz.osu.sportmeet.event.domain.AttendanceResponse;
import cz.osu.sportmeet.event.persistence.entity.Attendance;
import cz.osu.sportmeet.event.persistence.entity.AttendanceId;
import cz.osu.sportmeet.event.persistence.entity.Event;
import cz.osu.sportmeet.event.persistence.repository.AttendanceRepository;
import cz.osu.sportmeet.event.persistence.repository.EventRepository;
import cz.osu.sportmeet.group.api.access.GroupEventAccessFacade;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Coordinates authorization, occurrence locking and attendance persistence.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Service
public class AttendanceFacadeImpl implements AttendanceFacade
{
    private final EventRepository events;
    private final AttendanceRepository attendance;
    private final GroupEventAccessFacade access;
    private final UserLookupFacade users;
    private final AttendanceValidator validator;

    /**
     * Initializes attendance dependencies.
     */
    public AttendanceFacadeImpl(EventRepository events, AttendanceRepository attendance,
                                GroupEventAccessFacade access, UserLookupFacade users, AttendanceValidator validator)
    {
        this.events = Preconditions.checkNotNull(events, "events must not be null");
        this.attendance = Preconditions.checkNotNull(attendance, "attendance must not be null");
        this.access = Preconditions.checkNotNull(access, "access must not be null");
        this.users = Preconditions.checkNotNull(users, "users must not be null");
        this.validator = Preconditions.checkNotNull(validator, "validator must not be null");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public AttendanceOverview getAttendance(String login, Long groupId, Long eventId)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Long userId = access.requireAttendanceReadPermission(login, groupId);
        Event event = events.findByIdAndGroupIdAndValidTrue(eventId, groupId).orElseThrow(EventNotFoundException::new);
        List<Attendance> responses = attendance.findByIdEventIdAndValidTrue(eventId);
        Optional<Attendance> mine = responses.stream().filter(a -> a.getId().getUserId().equals(userId)).findFirst();
        List<Long> going = responses.stream().filter(a -> a.getResponse() == AttendanceResponse.GOING)
                .map(a -> a.getId().getUserId()).toList();
        List<Participant> participants = users.findUserSummaries(going).stream()
                .map(u -> new Participant(u.id(), u.displayName()))
                .sorted(Comparator.comparing(Participant::displayName).thenComparing(Participant::userId)).toList();
        Preconditions.checkState(participants.size() == going.size(), "Missing participant profile");
        return new AttendanceOverview(eventId, mine.map(Attendance::getResponse).orElse(null),
                mine.map(Attendance::getRespondedAt).orElse(null), going.size(), event.getCapacityLimit(), participants);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public AttendanceUpdate respond(String login, Long groupId, Long eventId, AttendanceResponse response)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(response, "response must not be null");
        Long userId = access.requireAttendanceWritePermission(login, groupId);
        Event event = events.findForAttendanceByIdAndGroupIdAndValidTrue(eventId, groupId).orElseThrow(EventNotFoundException::new);
        // Recheck membership after waiting for a concurrent membership cleanup.
        access.requireAttendanceReadPermission(login, groupId);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        validator.validateOpen(event, now);
        AttendanceId id = new AttendanceId(eventId, userId);
        Optional<Attendance> existing = attendance.findById(id);
        long count = attendance.countByIdEventIdAndValidTrueAndResponse(eventId, AttendanceResponse.GOING);
        if (existing.filter(a -> a.isValid() && a.getResponse() == response).isPresent())
        {
            return new AttendanceUpdate(eventId, response, existing.orElseThrow().getRespondedAt(), count, event.getCapacityLimit());
        }
        boolean wasGoing = existing.filter(a -> a.isValid() && a.getResponse() == AttendanceResponse.GOING).isPresent();
        if (response == AttendanceResponse.GOING)
        {
            validator.validateCapacity(event, count);
            count++;
        } else if (wasGoing)
        {
            count--;
        }
        Attendance row = existing.orElseGet(() -> new Attendance(id, response, now));
        row.respond(response, now);
        attendance.saveAndFlush(row);
        return new AttendanceUpdate(eventId, response, row.getRespondedAt(), count, event.getCapacityLimit());
    }
}
