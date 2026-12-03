package cz.osu.sportmeet.group.persistence.repository;

import cz.osu.sportmeet.group.persistence.entity.Group;
import jakarta.persistence.LockModeType;
import org.jspecify.annotations.NullMarked;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Collection;
import java.util.Optional;

/**
 * Provides persistence operations for sports groups.
 * Group persistence is owned exclusively by the group module.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public interface GroupRepository extends JpaRepository<Group, Long>
{
    /**
     * Finds a technically valid group; invalidated groups are not available for regular use.
     *
     * @param id group identifier
     * @return valid group, or empty if it does not exist or has been invalidated
     */
    Optional<Group> findByIdAndValidTrue(Long id);

    /**
     * Finds one page of technically valid groups with the given identifiers.
     *
     * @param ids      group identifiers
     * @param pageable requested page and sorting
     * @return page of valid groups
     * @since 0.1.0
     */
    Page<Group> findByIdInAndValidTrue(Collection<Long> ids, Pageable pageable);

    /**
     * Finds a technically valid group and locks its row until the current transaction ends
     * ({@code SELECT ... FOR UPDATE}). Membership changes of one group therefore run one after another,
     * so concurrent attempts see each other's result. The lock does not increase the group version,
     * because it is a database lock and not an optimistic-locking update.
     *
     * @param id group identifier
     * @return locked valid group, or empty if it does not exist or has been invalidated
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Group> findLockedByIdAndValidTrue(Long id);
}
