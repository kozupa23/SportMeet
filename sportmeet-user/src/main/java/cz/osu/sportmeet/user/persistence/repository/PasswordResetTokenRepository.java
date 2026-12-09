package cz.osu.sportmeet.user.persistence.repository;

import cz.osu.sportmeet.user.persistence.entity.PasswordResetToken;
import jakarta.persistence.LockModeType;
import org.jspecify.annotations.NullMarked;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * Persistent, transactionally consumed recovery credentials.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long>
{
    /**
     * Locates a token without acquiring a lock; used only to discover its account.
     *
     * @param tokenHash SHA-256 digest
     * @return matching token
     */
    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /**
     * Locks the token after the corresponding user row has been locked.
     *
     * @param tokenHash SHA-256 digest
     * @return locked token
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PasswordResetToken t where t.tokenHash = :tokenHash")
    Optional<PasswordResetToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    /**
     * Invalidates every outstanding credential of this user.
     *
     * @param userId account identifier
     * @param now    invalidation timestamp
     */
    @Modifying(flushAutomatically = true)
    @Query("update PasswordResetToken t set t.consumedAt = :now " +
            "where t.userId = :userId and t.consumedAt is null")
    void revokeOutstanding(@Param("userId") Long userId, @Param("now") OffsetDateTime now);
}
