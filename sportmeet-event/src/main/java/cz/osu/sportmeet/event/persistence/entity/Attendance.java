package cz.osu.sportmeet.event.persistence.entity;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.domain.AttendanceResponse;
import cz.osu.sportmeet.event.persistence.schema.AttendanceSchema;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * Current response to one event occurrence.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Entity
@Table(name = AttendanceSchema.TABLE_NAME)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Attendance
{
    @EmbeddedId
    private @Nullable AttendanceId id;
    @Enumerated(EnumType.STRING)
    @Column(name = AttendanceSchema.RESPONSE, nullable = false, length = 32)
    private @Nullable AttendanceResponse response;
    @Column(name = AttendanceSchema.RESPONDED_AT, nullable = false)
    private @Nullable OffsetDateTime respondedAt;
    @Column(name = AttendanceSchema.VALID, nullable = false)
    private boolean valid;

    /**
     * Creates a response.
     *
     * @param id       response key
     * @param response decision
     * @param time     server time
     */
    public Attendance(AttendanceId id, AttendanceResponse response, OffsetDateTime time)
    {
        this.id = Preconditions.checkNotNull(id, "id must not be null");
        respond(response, time);
    }

    /**
     * Updates or reactivates a response.
     *
     * @param response decision
     * @param time     server time
     */
    public void respond(AttendanceResponse response, OffsetDateTime time)
    {
        this.response = Preconditions.checkNotNull(response, "response must not be null");
        this.respondedAt = Preconditions.checkNotNull(time, "time must not be null");
        this.valid = true;
    }

    /**
     * Invalidates the response without changing the historical decision.
     */
    public void invalidate()
    {
        valid = false;
    }

    public AttendanceId getId()
    {
        return Preconditions.checkNotNull(id, "id has not been initialized");
    }

    public AttendanceResponse getResponse()
    {
        return Preconditions.checkNotNull(response, "response has not been initialized");
    }

    public OffsetDateTime getRespondedAt()
    {
        return Preconditions.checkNotNull(respondedAt, "respondedAt has not been initialized");
    }
}
