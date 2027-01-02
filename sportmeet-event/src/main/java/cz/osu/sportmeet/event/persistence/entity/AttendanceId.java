package cz.osu.sportmeet.event.persistence.entity;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.persistence.schema.AttendanceSchema;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.NullMarked;

import java.io.Serializable;

/**
 * Identifies the single response of a user to an occurrence.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AttendanceId implements Serializable
{
    @Column(name = AttendanceSchema.EVENT_ID, nullable = false)
    private Long eventId;
    @Column(name = AttendanceSchema.USER_ID, nullable = false)
    private Long userId;

    /**
     * Creates the key.
     *
     * @param eventId occurrence
     * @param userId  respondent
     */
    public AttendanceId(Long eventId, Long userId)
    {
        this.eventId = Preconditions.checkNotNull(eventId, "eventId must not be null");
        this.userId = Preconditions.checkNotNull(userId, "userId must not be null");
    }
}
