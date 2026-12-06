package cz.osu.sportmeet.group.application;

import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import cz.osu.sportmeet.group.domain.GroupHistoryAttribute;
import cz.osu.sportmeet.group.domain.event.GroupAttributeChanged;
import cz.osu.sportmeet.group.domain.event.MembershipChanged;
import cz.osu.sportmeet.group.persistence.entity.GroupHistory;
import cz.osu.sportmeet.group.persistence.repository.GroupHistoryRepository;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Verifies that a group change event is translated into exactly one history entry.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class GroupHistoryRecorderTest
{
    @Test
    void persistsOneEntryPerEvent()
    {
        GroupHistoryRepository history = mock(GroupHistoryRepository.class);
        OffsetDateTime at = OffsetDateTime.parse("2026-11-24T18:00:00Z");

        new GroupHistoryRecorder(history).on(new GroupAttributeChanged(3L, GroupHistoryAttribute.NAME,
                "Florbal", "Florbal Ostrava", 7L, DataInfoObjectType.USER, at));

        ArgumentCaptor<GroupHistory> saved = ArgumentCaptor.forClass(GroupHistory.class);
        verify(history).save(saved.capture());
        assertThat(saved.getValue())
                .extracting(GroupHistory::getGroupId, GroupHistory::getMemberUserId, GroupHistory::getAttributeName,
                        GroupHistory::getOldValue, GroupHistory::getNewValue, GroupHistory::getChangedBy,
                        GroupHistory::getChangedByType, GroupHistory::getChangedAt)
                .containsExactly(3L, null, GroupHistoryAttribute.NAME, "Florbal", "Florbal Ostrava", 7L,
                        DataInfoObjectType.USER, at);
    }

    @Test
    void recordsMembershipChangeWithAffectedMember()
    {
        GroupHistoryRepository history = mock(GroupHistoryRepository.class);
        OffsetDateTime at = OffsetDateTime.parse("2026-11-24T18:00:00Z");

        new GroupHistoryRecorder(history).on(new MembershipChanged(3L, 11L, 9L, GroupHistoryAttribute.MEMBERSHIP_ROLE,
                null, "MEMBER", 7L, DataInfoObjectType.USER, at));

        ArgumentCaptor<GroupHistory> saved = ArgumentCaptor.forClass(GroupHistory.class);
        verify(history).save(saved.capture());
        assertThat(saved.getValue())
                .extracting(GroupHistory::getGroupId, GroupHistory::getMembershipId,
                        GroupHistory::getMemberUserId, GroupHistory::getAttributeName,
                        GroupHistory::getOldValue, GroupHistory::getNewValue, GroupHistory::getChangedBy,
                        GroupHistory::getChangedByType, GroupHistory::getChangedAt)
                .containsExactly(3L, 11L, 9L, GroupHistoryAttribute.MEMBERSHIP_ROLE, null, "MEMBER", 7L,
                        DataInfoObjectType.USER, at);
    }
}
