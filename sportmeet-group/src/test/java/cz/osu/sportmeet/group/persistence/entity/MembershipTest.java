package cz.osu.sportmeet.group.persistence.entity;

import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import cz.osu.sportmeet.group.domain.GroupHistoryAttribute;
import cz.osu.sportmeet.group.domain.MembershipRole;
import cz.osu.sportmeet.group.domain.MembershipStatus;
import cz.osu.sportmeet.group.domain.event.MembershipChanged;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;

import static cz.osu.sportmeet.common.persistence.DataInfoObjectType.USER;
import static cz.osu.sportmeet.group.domain.GroupHistoryAttribute.MEMBERSHIP_ROLE;
import static cz.osu.sportmeet.group.domain.GroupHistoryAttribute.MEMBERSHIP_STATUS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies the initial state and history events of the owner and added-member memberships.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class MembershipTest
{
    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-11-20T18:00:00Z");

    @Test
    void ownerMembershipIsActiveAndCreatedByFounder()
    {
        Membership membership = Membership.owner(3L, 7L, CREATED_AT);

        assertThat(membership.getGroupId()).isEqualTo(3L);
        assertThat(membership.getUserId()).isEqualTo(7L);
        assertThat(membership.getRole()).isEqualTo(MembershipRole.OWNER);
        assertThat(membership.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(membership.getEndedAt()).isNull();
        assertThat(membership.isValid()).isTrue();
        assertThat(membership.getDataInfo().getCreated()).isEqualTo(CREATED_AT);
        assertThat(membership.getDataInfo().getCreatedByObjectType()).isEqualTo(DataInfoObjectType.USER);
        assertThat(membership.getDataInfo().getCreatedByObjectId()).contains(7L);
    }

    @Test
    void ownerMembershipRecordsJoiningInHistoryEvents()
    {
        Membership membership = Membership.owner(3L, 7L, CREATED_AT);
        ReflectionTestUtils.setField(membership, "id", 11L);

        assertThat(membership.getDomainEvents()).containsExactly(
                new MembershipChanged(3L, 11L, 7L, MEMBERSHIP_STATUS, null, "ACTIVE", 7L, USER, CREATED_AT),
                new MembershipChanged(3L, 11L, 7L, MEMBERSHIP_ROLE, null, "OWNER", 7L, USER, CREATED_AT));
    }

    @Test
    void addedMemberIsActiveMemberCreatedByWhoAddedIt()
    {
        Membership membership = Membership.member(3L, 9L, 7L, CREATED_AT);

        assertThat(membership.getGroupId()).isEqualTo(3L);
        assertThat(membership.getUserId()).isEqualTo(9L);
        assertThat(membership.getRole()).isEqualTo(MembershipRole.MEMBER);
        assertThat(membership.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(membership.getEndedAt()).isNull();
        assertThat(membership.isValid()).isTrue();
        assertThat(membership.getDataInfo().getCreated()).isEqualTo(CREATED_AT);
        assertThat(membership.getDataInfo().getCreatedByObjectType()).isEqualTo(DataInfoObjectType.USER);
        assertThat(membership.getDataInfo().getCreatedByObjectId()).contains(7L);
        ReflectionTestUtils.setField(membership, "id", 12L);
        assertThat(membership.getDomainEvents()).containsExactly(
                new MembershipChanged(3L, 12L, 9L, MEMBERSHIP_STATUS, null, "ACTIVE", 7L, USER, CREATED_AT),
                new MembershipChanged(3L, 12L, 9L, MEMBERSHIP_ROLE, null, "MEMBER", 7L, USER, CREATED_AT));
    }

    @Test
    void endingActiveMemberKeepsHistoricalDataAndRecordsChange()
    {
        Membership membership = Membership.member(3L, 9L, 7L, CREATED_AT);
        ReflectionTestUtils.setField(membership, "id", 12L);
        OffsetDateTime endedAt = CREATED_AT.plusHours(1);

        membership.end(endedAt, 7L);

        assertThat(membership.getStatus()).isEqualTo(MembershipStatus.ENDED);
        assertThat(membership.getEndedAt()).isEqualTo(endedAt);
        assertThat(membership.getRole()).isEqualTo(MembershipRole.MEMBER);
        assertThat(membership.isValid()).isTrue();
        assertThat(membership.getGroupId()).isEqualTo(3L);
        assertThat(membership.getUserId()).isEqualTo(9L);
        assertThat(membership.getDataInfo().getCreated()).isEqualTo(CREATED_AT);
        assertThat(membership.getDataInfo().getModifiedByObjectId()).contains(7L);
        assertThat(membership.getDomainEvents()).last().isEqualTo(
                new MembershipChanged(3L, 12L, 9L, MEMBERSHIP_STATUS, "ACTIVE", "ENDED", 7L, USER, endedAt));
    }

    @Test
    void endedMembershipCannotEndAgain()
    {
        Membership membership = Membership.member(3L, 9L, 7L, CREATED_AT);
        membership.end(CREATED_AT.plusHours(1), 7L);

        assertThatThrownBy(() -> membership.end(CREATED_AT.plusHours(2), 7L))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void ownerMembershipCannotEnd()
    {
        Membership membership = Membership.owner(3L, 7L, CREATED_AT);

        assertThatThrownBy(() -> membership.end(CREATED_AT.plusHours(1), 7L))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void membershipCannotEndBeforeItStarted()
    {
        Membership membership = Membership.member(3L, 9L, 7L, CREATED_AT);

        assertThatThrownBy(() -> membership.end(CREATED_AT.minusSeconds(1), 7L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(membership.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(membership.getEndedAt()).isNull();
    }

    @Test
    void membershipEventRejectsGroupAttribute()
    {
        assertThatThrownBy(() -> new MembershipChanged(3L, 11L, 9L, GroupHistoryAttribute.NAME, null, "x", 7L, USER,
                CREATED_AT)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void membershipEventRejectsMissingMembershipId()
    {
        assertThatThrownBy(() -> new MembershipChanged(3L, null, 9L, MEMBERSHIP_STATUS, null, "ACTIVE", 7L, USER,
                CREATED_AT)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void historyEntryRejectsMissingMembershipId()
    {
        assertThatThrownBy(() -> GroupHistory.ofMembershipAttribute(3L, null, 9L, MEMBERSHIP_STATUS, null, "ACTIVE",
                7L, USER, CREATED_AT)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void domainEventsRequirePersistedMembership()
    {
        Membership membership = Membership.owner(3L, 7L, CREATED_AT);

        assertThatThrownBy(membership::getDomainEvents).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void idIsUnavailableBeforePersistence()
    {
        Membership membership = Membership.owner(3L, 7L, CREATED_AT);

        assertThatThrownBy(membership::getId).isInstanceOf(IllegalStateException.class);
    }
}
