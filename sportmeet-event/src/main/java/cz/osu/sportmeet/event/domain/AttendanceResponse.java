package cz.osu.sportmeet.event.domain;

import org.jspecify.annotations.NullMarked;

/**
 * Decision about attendance at one occurrence.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public enum AttendanceResponse
{
    GOING,
    NOT_GOING
}
