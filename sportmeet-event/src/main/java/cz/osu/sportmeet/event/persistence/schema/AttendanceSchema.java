package cz.osu.sportmeet.event.persistence.schema;

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.NullMarked;

/**
 * Table and column names of the attendance entity.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@UtilityClass
public class AttendanceSchema
{
    public static final String TABLE_NAME = "T_ATTENDANCE";
    public static final String EVENT_ID = "EVENT_ID";
    public static final String USER_ID = "USER_ID";
    public static final String RESPONSE = "RESPONSE";
    public static final String RESPONDED_AT = "RESPONDED_AT";
    public static final String VALID = "VALID";
}
