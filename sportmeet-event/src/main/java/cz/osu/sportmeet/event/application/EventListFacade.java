package cz.osu.sportmeet.event.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.common.application.PageResult;
import cz.osu.sportmeet.event.application.dto.EventListItem;
import cz.osu.sportmeet.event.domain.AttendanceFilter;
import cz.osu.sportmeet.event.domain.AttendanceResponse;
import cz.osu.sportmeet.event.domain.EventStatus;
import cz.osu.sportmeet.event.persistence.entity.Attendance;
import cz.osu.sportmeet.event.persistence.entity.Event;
import cz.osu.sportmeet.event.persistence.repository.AttendanceRepository;
import cz.osu.sportmeet.event.persistence.repository.EventRepository;
import cz.osu.sportmeet.group.api.access.GroupEventAccessFacade;
import jakarta.persistence.criteria.Predicate;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only event overview with database pagination and attendance filtering.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Service
public class EventListFacade
{
    private final GroupEventAccessFacade access;
    private final EventRepository events;
    private final AttendanceRepository attendance;

    /**
     * Initializes the overview dependencies.
     */
    public EventListFacade(GroupEventAccessFacade access, EventRepository events, AttendanceRepository attendance)
    {
        this.access = Preconditions.checkNotNull(access);
        this.events = Preconditions.checkNotNull(events);
        this.attendance = Preconditions.checkNotNull(attendance);
    }

    /**
     * Lists accessible events with optional group, status, start-time and attendance restrictions.
     * The lower time bound is inclusive and the upper bound exclusive.
     *
     * @return page of event summaries
     */
    @Transactional(readOnly = true)
    public PageResult<EventListItem> list(String login, @Nullable Long groupId, int page, int size,
                                          @Nullable EventStatus status, @Nullable OffsetDateTime from, @Nullable OffsetDateTime to,
                                          @Nullable AttendanceFilter filter)
    {
        Preconditions.checkNotNull(login);
        InvalidInputException.check(page >= 0, "Page must not be negative.");
        InvalidInputException.check(size >= 1 && size <= 100, "Page size must be between 1 and 100.");
        InvalidInputException.check(page <= Integer.MAX_VALUE / size, "Page is too large.");
        InvalidInputException.check(from == null || to == null || from.isBefore(to), "From must precede to.");
        var scope = access.resolveEventReadScope(login, groupId);
        if (scope.groups().isEmpty())
        {
            return new PageResult<>(List.of(), page, size, 0, 0);
        }
        Specification<Event> specification = (root, query, cb) ->
        {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isTrue(root.get("valid")));
            predicates.add(root.get("groupId").in(scope.groups().keySet()));
            if (status != null)
            {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (from != null)
            {
                predicates.add(cb.greaterThanOrEqualTo(root.get("startsAt"), from));
            }
            if (to != null)
            {
                predicates.add(cb.lessThan(root.get("startsAt"), to));
            }
            if (filter != null)
            {
                var subquery = Preconditions.checkNotNull(query).subquery(Long.class);
                var response = subquery.from(Attendance.class);
                List<Predicate> conditions = new ArrayList<>();
                conditions.add(cb.equal(response.get("id").get("eventId"), root.get("id")));
                conditions.add(cb.equal(response.get("id").get("userId"), scope.userId()));
                conditions.add(cb.isTrue(response.get("valid")));
                if (filter != AttendanceFilter.UNANSWERED)
                {
                    conditions.add(cb.equal(response.get("response"), AttendanceResponse.valueOf(filter.name())));
                }
                subquery.select(response.get("id").get("eventId")).where(conditions.toArray(Predicate[]::new));
                predicates.add(filter == AttendanceFilter.UNANSWERED ? cb.not(cb.exists(subquery)) : cb.exists(subquery));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
        var result = events.findAll(specification, PageRequest.of(page, size, Sort.by("startsAt", "id")));
        List<Long> ids = result.getContent().stream().map(Event::getId).toList();
        Map<Long, Long> counts = new HashMap<>();
        Map<Long, AttendanceResponse> mine = new HashMap<>();
        if (!ids.isEmpty())
        {
            attendance.countForEvents(ids, AttendanceResponse.GOING).forEach(c -> counts.put(c.getEventId(), c.getTotal()));
            attendance.findByIdEventIdInAndIdUserIdAndValidTrue(ids, scope.userId())
                    .forEach(a -> mine.put(a.getId().getEventId(), a.getResponse()));
        }
        List<EventListItem> content = result.getContent().stream().map(event -> new EventListItem(event.getId(), event.getGroupId(),
                Preconditions.checkNotNull(scope.groups().get(event.getGroupId())), event.getTitle(), event.getPlace(), event.getStartsAt(),
                event.getEndsAt(), event.getRegistrationDeadline(), event.getStatus(), event.getCapacityLimit(),
                counts.getOrDefault(event.getId(), 0L), mine.get(event.getId()))).toList();

        return new PageResult<>(content, page, size, result.getTotalElements(), result.getTotalPages());
    }
}
