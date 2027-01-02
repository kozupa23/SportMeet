package cz.osu.sportmeet.group.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.group.api.lifecycle.GroupMembershipEnded;
import cz.osu.sportmeet.group.domain.GroupHistoryAttribute;
import cz.osu.sportmeet.group.domain.MembershipStatus;
import cz.osu.sportmeet.group.domain.event.MembershipChanged;
import org.jspecify.annotations.NullMarked;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Translates internal membership history events into a public lifecycle contract.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Component
public class MembershipLifecyclePublisher
{
    private final ApplicationEventPublisher publisher;

    /**
     * Initializes the synchronous publisher.
     *
     * @param publisher application event publisher
     */
    public MembershipLifecyclePublisher(ApplicationEventPublisher publisher)
    {
        this.publisher = Preconditions.checkNotNull(publisher, "publisher must not be null");
    }

    /**
     * Publishes membership termination inside the owning transaction.
     *
     * @param event internal membership change
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(MembershipChanged event)
    {
        Preconditions.checkNotNull(event, "event must not be null");
        if (event.attribute() == GroupHistoryAttribute.MEMBERSHIP_STATUS
                && MembershipStatus.ENDED.name().equals(event.newValue()))
        {
            publisher.publishEvent(new GroupMembershipEnded(event.groupId(), event.memberUserId(), event.changedAt()));
        }
    }
}
