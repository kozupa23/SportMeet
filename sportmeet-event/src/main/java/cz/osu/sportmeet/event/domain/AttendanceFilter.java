package cz.osu.sportmeet.event.domain;

/**
 * Filter for the current user’s attendance, including absence of a response.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
public enum AttendanceFilter
{
    GOING, NOT_GOING, UNANSWERED
}
