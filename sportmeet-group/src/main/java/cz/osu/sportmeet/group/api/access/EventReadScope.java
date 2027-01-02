package cz.osu.sportmeet.group.api.access;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.NullMarked;

import java.util.Map;

/**
 * Authorized user and valid groups available for event reads.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record EventReadScope(Long userId, Map<Long, String> groups)
{
    /**
     * Creates an immutable authorization snapshot.
     */
    public EventReadScope
    {
        Preconditions.checkNotNull(userId, "userId must not be null");
        groups = Map.copyOf(groups);
    }
}
