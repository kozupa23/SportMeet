package cz.osu.sportmeet.event.api.dto;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.NullMarked;

/**
 * Safe identification of the original event author.
 *
 * @param userId      user identifier
 * @param displayName visible name
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record EventAuthorResponse(Long userId,
                                  String displayName)
{
    /**
     * Validates required values.
     *
     * @param userId      user identifier
     * @param displayName visible name
     */
    public EventAuthorResponse
    {
        Preconditions.checkNotNull(userId, "userId must not be null");
        Preconditions.checkNotNull(displayName, "displayName must not be null");
    }
}
