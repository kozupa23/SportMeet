package cz.osu.sportmeet.discussion.persistence.entity;

import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

/**
 * Factory rules of the discussion thread entity.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class DiscussionThreadTest
{
    private static final OffsetDateTime CREATED = OffsetDateTime.parse("2026-12-28T10:15:00Z");

    @Test
    void newThreadIsValidAndOwnedByItsAuthor()
    {
        DiscussionThread thread = DiscussionThread.create(12L, 3L, "Doprava", CREATED);

        assertThat(thread.getDiscussionId()).isEqualTo(12L);
        assertThat(thread.getAuthorId()).isEqualTo(3L);
        assertThat(thread.getTitle()).isEqualTo("Doprava");
        assertThat(thread.isValid()).isTrue();
        assertThat(thread.getVersion()).isNull();
        assertThat(thread.getDataInfo().getCreated()).isEqualTo(CREATED);
        assertThat(thread.getDataInfo().getCreatedByObjectId()).contains(3L);
        assertThat(thread.getDataInfo().getCreatedByObjectType()).isEqualTo(DataInfoObjectType.USER);
    }

    @Test
    @SuppressWarnings("DataFlowIssue")
    void invalidValuesAreRejected()
    {
        assertThatNullPointerException().isThrownBy(() -> DiscussionThread.create(null, 3L, "Doprava", CREATED));
        assertThatNullPointerException().isThrownBy(() -> DiscussionThread.create(12L, null, "Doprava", CREATED));
        assertThatNullPointerException().isThrownBy(() -> DiscussionThread.create(12L, 3L, null, CREATED));
        assertThatNullPointerException().isThrownBy(() -> DiscussionThread.create(12L, 3L, "Doprava", null));
        assertThatIllegalArgumentException().isThrownBy(() -> DiscussionThread.create(12L, 3L, "", CREATED));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> DiscussionThread.create(12L, 3L, "x".repeat(151), CREATED));
    }
}
