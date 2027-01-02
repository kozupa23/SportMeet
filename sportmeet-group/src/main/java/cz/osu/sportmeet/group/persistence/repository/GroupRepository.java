package cz.osu.sportmeet.group.persistence.repository;

import cz.osu.sportmeet.group.domain.MembershipStatus;
import cz.osu.sportmeet.group.persistence.entity.Group;
import jakarta.persistence.LockModeType;
import org.jspecify.annotations.NullMarked;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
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
     * Returns valid groups with a current membership of the given user.
     */
    @Query("""
            select g from Group g where g.valid = true and exists
            (select m.id from Membership m where m.groupId = g.id and m.userId = :userId
            and m.valid = true and m.status = :status)
            """)
    List<Group> findValidGroupsForMember(@Param("userId") Long userId,
                                         @Param("status") MembershipStatus status);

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
     * Finds a technically valid group for a membership change without locking its row. The group version is
     * increased when the transaction commits ({@code OPTIMISTIC_FORCE_INCREMENT}) and checked at the same time,
     * so a concurrent change of the group or of its members ends in a conflict. Nothing is locked while reading;
     * at commit the version {@code UPDATE} waits only for a concurrent committer of the same group.
     * This is the same mechanism that protects editing of a group.
     * <p>
     * Rules: (1) this finder must be the first load of the group in the transaction, because Hibernate registers
     * the forced increment only on a fresh load and an already managed group would silently skip it;
     * (2) every operation that changes memberships must load the group through this finder, otherwise
     * concurrent membership changes are not detected.
     *
     * @param id group identifier
     * @return valid group, or empty if it does not exist or has been invalidated
     */
    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    Optional<Group> findForMembershipChangeByIdAndValidTrue(Long id);

    /**
     * Checks the group version at commit without incrementing it.
     *
     * @param id group identifier
     * @return valid group
     */
    @Lock(LockModeType.OPTIMISTIC)
    Optional<Group> findForAttendanceByIdAndValidTrue(Long id);
}
