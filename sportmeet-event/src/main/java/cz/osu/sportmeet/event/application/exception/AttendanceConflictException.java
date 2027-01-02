package cz.osu.sportmeet.event.application.exception;

import com.google.common.base.Preconditions;
import lombok.Getter;
import org.jspecify.annotations.NullMarked;

/**
 * A business conflict preventing an attendance change.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@Getter
@NullMarked
public final class AttendanceConflictException extends RuntimeException
{
    /**
     * -- GETTER --
     *
     * @return stable machine-readable reason
     */
    private final String code;

    /**
     * Creates a safe conflict.
     *
     * @param code    machine-readable reason
     * @param message safe detail
     */
    public AttendanceConflictException(String code, String message)
    {
        super(Preconditions.checkNotNull(message, "message must not be null"));
        this.code = Preconditions.checkNotNull(code, "code must not be null");
    }
}
