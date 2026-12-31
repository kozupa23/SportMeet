package cz.osu.sportmeet.discussion.persistence.entity;

import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

/**
 * Factory rules of the discussion entity.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class DiscussionTest
{
    private static final OffsetDateTime CREATED = OffsetDateTime.parse("2026-12-28T10:15:00Z");

    @Test
    void discussionOfAnEventHasNoGroup()
    {
        Discussion discussion = Discussion.forEvent(12L, 3L, CREATED);

        assertThat(discussion.getEventId()).isEqualTo(12L);
        assertThat(discussion.getGroupId()).isNull();
        assertThat(discussion.isValid()).isTrue();
        assertThat(discussion.getDataInfo().getCreated()).isEqualTo(CREATED);
        assertThat(discussion.getDataInfo().getCreatedByObjectId()).contains(3L);
        assertThat(discussion.getDataInfo().getCreatedByObjectType()).isEqualTo(DataInfoObjectType.USER);
    }

    @Test
    void discussionOfAGroupHasNoEvent()
    {
        Discussion discussion = Discussion.forGroup(12L, 3L, CREATED);

        assertThat(discussion.getGroupId()).isEqualTo(12L);
        assertThat(discussion.getEventId()).isNull();
        assertThat(discussion.isValid()).isTrue();
        assertThat(discussion.getDataInfo().getCreated()).isEqualTo(CREATED);
        assertThat(discussion.getDataInfo().getCreatedByObjectId()).contains(3L);
        assertThat(discussion.getDataInfo().getCreatedByObjectType()).isEqualTo(DataInfoObjectType.USER);
    }

    @Test
    @SuppressWarnings("DataFlowIssue")
    void missingValuesAreRejected()
    {
        assertThatNullPointerException().isThrownBy(() -> Discussion.forEvent(null, 3L, CREATED));
        assertThatNullPointerException().isThrownBy(() -> Discussion.forEvent(12L, null, CREATED));
        assertThatNullPointerException().isThrownBy(() -> Discussion.forEvent(12L, 3L, null));
        assertThatNullPointerException().isThrownBy(() -> Discussion.forGroup(null, 3L, CREATED));
        assertThatNullPointerException().isThrownBy(() -> Discussion.forGroup(12L, null, CREATED));
        assertThatNullPointerException().isThrownBy(() -> Discussion.forGroup(12L, 3L, null));
    }
}
