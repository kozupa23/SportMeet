package cz.osu.sportmeet.user.persistence.entity;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.user.persistence.schema.PasswordResetTokenSchema;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * One-time recovery credential. Only its SHA-256 digest is persisted.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Getter
@Entity
@Table(name = PasswordResetTokenSchema.TABLE_NAME)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PasswordResetToken
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = PasswordResetTokenSchema.ID, nullable = false)
    private @Nullable Long id;

    @Column(name = PasswordResetTokenSchema.USER_ID, nullable = false)
    private Long userId;

    @Column(name = PasswordResetTokenSchema.TOKEN_HASH, nullable = false, length = 64, updatable = false)
    private String tokenHash;

    @Column(name = PasswordResetTokenSchema.CREDENTIALS_VERSION, nullable = false, updatable = false)
    private long credentialsVersion;

    @Column(name = PasswordResetTokenSchema.CREATED_AT, nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = PasswordResetTokenSchema.EXPIRES_AT, nullable = false, updatable = false)
    private OffsetDateTime expiresAt;

    @Column(name = PasswordResetTokenSchema.CONSUMED_AT)
    private @Nullable OffsetDateTime consumedAt;

    /**
     * Creates a new credential for a known account.
     *
     * @param userId             account identifier
     * @param tokenHash          SHA-256 hex digest
     * @param credentialsVersion revision of account credentials at issue time
     * @param now                creation timestamp
     * @param expiresAt          expiration timestamp
     * @return newly issued credential
     */
    public static PasswordResetToken issue(Long userId, String tokenHash, long credentialsVersion,
                                           OffsetDateTime now, OffsetDateTime expiresAt)
    {
        Preconditions.checkNotNull(userId, "userId must not be null");
        Preconditions.checkArgument(tokenHash.matches("[0-9a-f]{64}"),
                "Invalid token digest");
        Preconditions.checkNotNull(now, "now must not be null");
        Preconditions.checkArgument(expiresAt.isAfter(now),
                "Expiry must be after creation");

        PasswordResetToken token = new PasswordResetToken();
        token.userId = userId;
        token.tokenHash = tokenHash;
        token.credentialsVersion = credentialsVersion;
        token.createdAt = now;
        token.expiresAt = expiresAt;

        return token;
    }

    /**
     * Checks whether this credential can still be consumed.
     *
     * @param now current timestamp
     * @return true only while unused and not expired
     */
    public boolean isUsableAt(OffsetDateTime now)
    {
        Preconditions.checkNotNull(now, "now must not be null");

        return consumedAt == null && now.isBefore(expiresAt);
    }

    /**
     * Marks a credential as consumed.
     *
     * @param now consumption time
     */
    public void consume(OffsetDateTime now)
    {
        Preconditions.checkNotNull(now, "now must not be null");
        Preconditions.checkState(isUsableAt(now), "Recovery credential is not usable");
        consumedAt = now;
    }
}
