package cz.osu.sportmeet.discussion.application;

import cz.osu.sportmeet.discussion.persistence.entity.Discussion;
import cz.osu.sportmeet.discussion.persistence.repository.DiscussionRepository;
import cz.osu.sportmeet.event.api.lifecycle.EventCreated;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Creation of the discussion of a newly created event.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class EventDiscussionCreatorTest
{
    private static final OffsetDateTime CREATED = OffsetDateTime.parse("2026-12-28T10:15:00Z");

    private final DiscussionRepository discussionRepository = mock(DiscussionRepository.class);
    private final EventDiscussionCreator creator = new EventDiscussionCreator(discussionRepository);

    @Test
    void createsDiscussionOfTheEvent()
    {
        creator.on(new EventCreated(12L, 3L, CREATED));

        ArgumentCaptor<Discussion> saved = ArgumentCaptor.forClass(Discussion.class);
        verify(discussionRepository).save(saved.capture());
        assertThat(saved.getValue().getEventId()).isEqualTo(12L);
        assertThat(saved.getValue().getDataInfo().getCreatedByObjectId()).contains(3L);
        assertThat(saved.getValue().getDataInfo().getCreated()).isEqualTo(CREATED);
    }
}
