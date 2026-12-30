package cz.osu.sportmeet.discussion.persistence.schema;

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.NullMarked;

/**
 * Table and column names of discussion threads.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@UtilityClass
public class DiscussionThreadSchema
{
    public static final String TABLE_NAME = "T_DISCUSSION_THREAD";
    public static final String ID = "ID";
    public static final String DISCUSSION_ID = "DISCUSSION_ID";
    public static final String AUTHOR_ID = "AUTHOR_ID";
    public static final String TITLE = "TITLE";
    public static final String VALID = "VALID";
    public static final String VERSION = "VERSION";
}
