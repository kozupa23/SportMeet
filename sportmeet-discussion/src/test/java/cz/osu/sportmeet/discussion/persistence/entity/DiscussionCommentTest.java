package cz.osu.sportmeet.discussion.persistence.entity;

import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

/**
 * Factory rules of the comment entity.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class DiscussionCommentTest
{
    private static final OffsetDateTime CREATED = OffsetDateTime.parse("2026-12-29T10:15:00Z");

    @Test
    void topLevelCommentIsValidAndHasNoParent()
    {
        DiscussionComment comment = DiscussionComment.createTopLevel(7L, 3L, "Kde je sraz?", CREATED);

        assertThat(comment.getThreadId()).isEqualTo(7L);
        assertThat(comment.getParentId()).isNull();
        assertThat(comment.getAuthorId()).isEqualTo(3L);
        assertThat(comment.getContent()).isEqualTo("Kde je sraz?");
        assertThat(comment.isValid()).isTrue();
        assertThat(comment.getVersion()).isNull();
        assertThat(comment.getDataInfo().getCreated()).isEqualTo(CREATED);
        assertThat(comment.getDataInfo().getCreatedByObjectId()).contains(3L);
        assertThat(comment.getDataInfo().getCreatedByObjectType()).isEqualTo(DataInfoObjectType.USER);
    }

    @Test
    void replyRefersToItsDirectParentInTheSameThread()
    {
        DiscussionComment reply = DiscussionComment.createReply(persisted(41L), 4L, "U haly", CREATED);
        ReflectionTestUtils.setField(reply, "id", 42L);

        DiscussionComment nested = DiscussionComment.createReply(reply, 3L, "Vpředu?", CREATED);

        assertThat(reply.getParentId()).isEqualTo(41L);
        assertThat(nested.getParentId()).isEqualTo(42L);
        assertThat(nested.getThreadId()).isEqualTo(7L);
        assertThat(nested.getAuthorId()).isEqualTo(3L);
        assertThat(nested.getContent()).isEqualTo("Vpředu?");
        assertThat(nested.isValid()).isTrue();
        assertThat(nested.getDataInfo().getCreated()).isEqualTo(CREATED);
        assertThat(nested.getDataInfo().getCreatedByObjectId()).contains(3L);
    }

    @Test
    void invalidOrUnsavedCommentCannotBeRepliedTo()
    {
        DiscussionComment invalid = persisted(41L);
        ReflectionTestUtils.setField(invalid, "valid", false);
        DiscussionComment unsaved = DiscussionComment.createTopLevel(7L, 3L, "Kde je sraz?", CREATED);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> DiscussionComment.createReply(invalid, 4L, "U haly", CREATED));
        assertThatIllegalStateException()
                .isThrownBy(() -> DiscussionComment.createReply(unsaved, 4L, "U haly", CREATED));
    }

    private static DiscussionComment persisted(long id)
    {
        DiscussionComment comment = DiscussionComment.createTopLevel(7L, 3L, "Kde je sraz?", CREATED);
        ReflectionTestUtils.setField(comment, "id", id);

        return comment;
    }

    @Test
    @SuppressWarnings("DataFlowIssue")
    void invalidValuesAreRejected()
    {
        assertThatNullPointerException()
                .isThrownBy(() -> DiscussionComment.createTopLevel(null, 3L, "Text", CREATED));
        assertThatNullPointerException()
                .isThrownBy(() -> DiscussionComment.createTopLevel(7L, null, "Text", CREATED));
        assertThatNullPointerException()
                .isThrownBy(() -> DiscussionComment.createTopLevel(7L, 3L, null, CREATED));
        assertThatNullPointerException()
                .isThrownBy(() -> DiscussionComment.createTopLevel(7L, 3L, "Text", null));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> DiscussionComment.createTopLevel(7L, 3L, "", CREATED));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> DiscussionComment.createTopLevel(7L, 3L, "x".repeat(2001), CREATED));
    }
}
