package cz.osu.sportmeet.discussion.persistence.schema;

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.NullMarked;

/**
 * Table and column names of discussions.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@UtilityClass
public class DiscussionSchema
{
    public static final String TABLE_NAME = "T_DISCUSSION";
    public static final String ID = "ID";
    public static final String GROUP_ID = "GROUP_ID";
    public static final String EVENT_ID = "EVENT_ID";
    public static final String VALID = "VALID";
    public static final String VERSION = "VERSION";
}
