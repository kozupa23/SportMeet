package cz.osu.sportmeet.group.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.group.domain.event.GroupAttributeChanged;
import cz.osu.sportmeet.group.domain.event.MembershipChanged;
import cz.osu.sportmeet.group.persistence.entity.GroupHistory;
import cz.osu.sportmeet.group.persistence.repository.GroupHistoryRepository;
import org.jspecify.annotations.NullMarked;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists every group attribute change and every membership change into {@code T_GROUP_HISTORY}.
 * Runs synchronously inside the transaction that changed the group or the membership, so the change
 * and its history are committed or rolled back together (UC-04 SR-04-05).
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Component
public class GroupHistoryRecorder
{
    private final GroupHistoryRepository groupHistoryRepository;

    /**
     * Creates a listener that persists group changes to the history.
     *
     * @param groupHistoryRepository repository for group history entries
     */
    public GroupHistoryRecorder(GroupHistoryRepository groupHistoryRepository)
    {
        this.groupHistoryRepository = Preconditions.checkNotNull(
                groupHistoryRepository, "groupHistoryRepository must not be null");
    }

    /**
     * Records one changed group attribute.
     *
     * @param event change raised by the group entity
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(GroupAttributeChanged event)
    {
        Preconditions.checkNotNull(event, "event must not be null");

        groupHistoryRepository.save(GroupHistory.ofGroupAttribute(event.groupId(), event.attribute(),
                event.oldValue(), event.newValue(), event.changedBy(), event.changedByType(), event.changedAt()));
    }

    /**
     * Records one changed membership attribute together with the affected member.
     *
     * @param event change raised by the membership entity
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(MembershipChanged event)
    {
        Preconditions.checkNotNull(event, "event must not be null");

        groupHistoryRepository.save(GroupHistory.ofMembershipAttribute(event.groupId(), event.membershipId(),
                event.memberUserId(), event.attribute(), event.oldValue(), event.newValue(), event.changedBy(),
                event.changedByType(), event.changedAt()));
    }
}
