package cz.osu.sportmeet.event.application.validation;

import cz.osu.sportmeet.event.application.exception.AttendanceConflictException;
import cz.osu.sportmeet.event.domain.EventStatus;
import cz.osu.sportmeet.event.persistence.entity.Event;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Verifies deadline and capacity boundaries.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class AttendanceValidatorTest
{
    private final AttendanceValidator validator = new AttendanceValidator();

    @Test
    void rejectsExactDeadlineAndFullCapacity()
    {
        Event event = mock(Event.class);
        OffsetDateTime deadline = OffsetDateTime.parse("2027-01-02T18:00:00Z");
        when(event.getStatus()).thenReturn(EventStatus.PLANNED);
        when(event.getRegistrationDeadline()).thenReturn(deadline);
        when(event.getCapacityLimit()).thenReturn(1);
        validator.validateOpen(event, deadline.minusNanos(1));
        validator.validateCapacity(event, 0);
        assertThatThrownBy(() -> validator.validateOpen(event, deadline)).isInstanceOf(AttendanceConflictException.class);
        assertThatThrownBy(() -> validator.validateCapacity(event, 1)).isInstanceOf(AttendanceConflictException.class);
    }
}
