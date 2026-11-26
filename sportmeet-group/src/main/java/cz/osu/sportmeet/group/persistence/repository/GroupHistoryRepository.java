package cz.osu.sportmeet.group.persistence.repository;

import cz.osu.sportmeet.group.persistence.entity.GroupHistory;
import org.jspecify.annotations.NullMarked;
import org.springframework.data.repository.Repository;

/**
 * Append-only access to the group change history: entries can be added, but the repository deliberately offers
 * no update or delete, so history cannot be changed or removed through the application (UC-04 SR-04-06).
 * Reading the history is a later story (UC-04 AF-12).
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public interface GroupHistoryRepository extends Repository<GroupHistory, Long>
{
    /**
     * Stores a new history entry.
     *
     * @param entry new history entry
     * @return stored entry with its generated identifier
     */
    GroupHistory save(GroupHistory entry);
}
