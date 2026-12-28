package cz.osu.sportmeet.event.api.access;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.NullMarked;

/**
 * Basic public information about an event, shared with other modules.
 *
 * @param id    event identifier
 * @param title event title
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record EventSummary(Long id, String title)
{
    /**
     * Creates the summary.
     *
     * @param id    event identifier
     * @param title event title
     */
    public EventSummary
    {
        Preconditions.checkNotNull(id, "id must not be null");
        Preconditions.checkNotNull(title, "title must not be null");
    }
}
