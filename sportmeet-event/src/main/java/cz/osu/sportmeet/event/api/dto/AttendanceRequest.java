package cz.osu.sportmeet.event.api.dto;

import cz.osu.sportmeet.event.domain.AttendanceResponse;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.NullMarked;

/**
 * Submitted decision; identity is taken from the session.
 *
 * @param response requested decision
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record AttendanceRequest(@NotNull AttendanceResponse response)
{
}
