package cz.osu.sportmeet.event.application.validation;

import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.event.application.dto.CreateEventInput;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies normalization and event creation invariants with a fixed reference timestamp.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class EventValidatorTest
{
    private static final OffsetDateTime NOW = OffsetDateTime.of(2027, 1, 15, 10, 0, 0, 0, ZoneOffset.UTC);
    private final EventValidator validator = new EventValidator();

    @Test
    void normalizesValidEventWithUnlimitedCapacity()
    {
        CreateEventInput input = validInput();
        CreateEventInput normalized = validator.validateCreation(input, NOW);

        assertThat(normalized.title()).isEqualTo("Florbal");
        assertThat(normalized.place()).isEqualTo("Hall A");
        assertThat(normalized.description()).isNull();
        assertThat(normalized.capacityLimit()).isNull();
    }

    @Test
    void rejectsPastStart()
    {
        CreateEventInput valid = validInput();
        assertThatThrownBy(() -> validator.validateCreation(withTimes(valid, NOW.minusMinutes(1),
                valid.endsAt(), valid.registrationDeadline()), NOW))
                .isInstanceOf(InvalidInputException.class);
    }

    @Test
    void rejectsStartAtExactlyNow()
    {
        CreateEventInput valid = validInput();
        assertThatThrownBy(() -> validator.validateCreation(withTimes(valid, NOW,
                valid.endsAt(), valid.registrationDeadline()), NOW))
                .isInstanceOf(InvalidInputException.class);
    }

    @Test
    void rejectsDeadlineAtNowOrInPast()
    {
        CreateEventInput valid = validInput();
        assertThatThrownBy(() -> validator.validateCreation(withTimes(valid, valid.startsAt(),
                valid.endsAt(), NOW), NOW)).isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> validator.validateCreation(withTimes(valid, valid.startsAt(),
                valid.endsAt(), NOW.minusSeconds(1)), NOW)).isInstanceOf(InvalidInputException.class);
    }

    @Test
    void rejectsDeadlineAfterOrAtStart()
    {
        CreateEventInput valid = validInput();
        assertThatThrownBy(() -> validator.validateCreation(withTimes(valid, valid.startsAt(),
                valid.endsAt(), valid.startsAt()), NOW)).isInstanceOf(InvalidInputException.class);
    }

    @Test
    void rejectsEndBeforeOrAtStart()
    {
        CreateEventInput valid = validInput();
        assertThatThrownBy(() -> validator.validateCreation(withTimes(valid, valid.startsAt(),
                valid.startsAt(), valid.registrationDeadline()), NOW)).isInstanceOf(InvalidInputException.class);
    }

    @Test
    void rejectsNonPositiveCapacity()
    {
        CreateEventInput valid = validInput();
        assertThatThrownBy(() -> validator.validateCreation(new CreateEventInput(valid.title(), valid.description(),
                valid.place(), valid.startsAt(), valid.endsAt(), valid.registrationDeadline(), 0), NOW))
                .isInstanceOf(InvalidInputException.class);
    }

    @Test
    void comparesAbsoluteTimeAcrossOffsets()
    {
        CreateEventInput valid = validInput();
        OffsetDateTime berlin = valid.startsAt().withOffsetSameInstant(ZoneOffset.ofHours(1));
        assertThat(validator.validateCreation(withTimes(valid, berlin,
                valid.endsAt(), valid.registrationDeadline()), NOW).startsAt()).isEqualTo(berlin);
    }

    private static CreateEventInput validInput()
    {
        return new CreateEventInput(" Florbal ", "  ", " Hall A ", NOW.plusDays(2),
                NOW.plusDays(2).plusHours(2), NOW.plusDays(1), null);
    }

    private static CreateEventInput withTimes(CreateEventInput original, OffsetDateTime start,
                                              OffsetDateTime end, OffsetDateTime deadline)
    {
        return new CreateEventInput(original.title(), original.description(), original.place(), start,
                end, deadline, original.capacityLimit());
    }
}
