package cz.osu.sportmeet.event.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * HTTP request for scheduling a non-recurring sports event.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record CreateEventRequest(
        @NotBlank @Size(max = 150) String title,
        @Nullable @Size(max = 2000) String description,
        @NotBlank @Size(max = 255) String place,
        @NotNull OffsetDateTime startsAt,
        @NotNull OffsetDateTime endsAt,
        @NotNull OffsetDateTime registrationDeadline,
        @Nullable @Positive Integer capacityLimit)
{
}
