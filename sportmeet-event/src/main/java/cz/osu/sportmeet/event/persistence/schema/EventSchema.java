package cz.osu.sportmeet.event.persistence.schema;

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.NullMarked;

/**
 * Table and column names of the event module.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@UtilityClass
public class EventSchema
{
    public static final String TABLE_NAME = "T_EVENT";
    public static final String ID = "ID";
    public static final String GROUP_ID = "GROUP_ID";
    public static final String AUTHOR_ID = "AUTHOR_ID";
    public static final String TITLE = "TITLE";
    public static final String DESCRIPTION = "DESCRIPTION";
    public static final String PLACE = "PLACE";
    public static final String STARTS_AT = "STARTS_AT";
    public static final String ENDS_AT = "ENDS_AT";
    public static final String REGISTRATION_DEADLINE = "REGISTRATION_DEADLINE";
    public static final String CAPACITY_LIMIT = "CAPACITY_LIMIT";
    public static final String STATUS = "STATUS";
    public static final String CANCELLED_AT = "CANCELLED_AT";
    public static final String COMPLETED_AT = "COMPLETED_AT";
    public static final String VALID = "VALID";
    public static final String VERSION = "VERSION";
}
