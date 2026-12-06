package cz.osu.sportmeet.group.persistence.entity;

import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import cz.osu.sportmeet.group.domain.GroupHistoryAttribute;
import cz.osu.sportmeet.group.domain.MembershipRole;
import cz.osu.sportmeet.group.domain.MembershipStatus;
import cz.osu.sportmeet.group.domain.event.MembershipChanged;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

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
        assertThat(Membership.owner(3L, 7L, CREATED_AT).getDomainEvents()).containsExactly(
                new MembershipChanged(3L, 7L, MEMBERSHIP_STATUS, null, "ACTIVE", 7L, USER, CREATED_AT),
                new MembershipChanged(3L, 7L, MEMBERSHIP_ROLE, null, "OWNER", 7L, USER, CREATED_AT));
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
        assertThat(membership.getDomainEvents()).containsExactly(
                new MembershipChanged(3L, 9L, MEMBERSHIP_STATUS, null, "ACTIVE", 7L, USER, CREATED_AT),
                new MembershipChanged(3L, 9L, MEMBERSHIP_ROLE, null, "MEMBER", 7L, USER, CREATED_AT));
    }

    @Test
    void membershipEventRejectsGroupAttribute()
    {
        assertThatThrownBy(() -> new MembershipChanged(3L, 9L, GroupHistoryAttribute.NAME, null, "x", 7L, USER,
                CREATED_AT)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void idIsUnavailableBeforePersistence()
    {
        Membership membership = Membership.owner(3L, 7L, CREATED_AT);

        assertThatThrownBy(membership::getId).isInstanceOf(IllegalStateException.class);
    }
}
