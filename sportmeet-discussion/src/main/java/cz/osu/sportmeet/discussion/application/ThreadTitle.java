package cz.osu.sportmeet.discussion.application;

import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.common.application.TextInput;
import cz.osu.sportmeet.discussion.persistence.entity.DiscussionThread;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * User rules of a discussion thread title.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
final class ThreadTitle
{
    private ThreadTitle()
    {
    }

    /**
     * Strips surrounding whitespace and validates the submitted title.
     * The length is measured in UTF-16 code units, so most emoji count as two characters.
     *
     * @param title submitted title, or null when it was not sent
     * @return title ready to be stored
     * @throws InvalidInputException if the title is missing, blank, too long or contains control characters
     * @author Radek Smiga
     * @since 0.1.0
     */
    static String normalize(@Nullable String title)
    {
        if (title == null)
        {
            throw new InvalidInputException("Thread title is required.");
        }
        String normalized = title.strip();
        InvalidInputException.check(TextInput.hasVisibleCharacter(normalized), "Thread title must not be blank.");
        InvalidInputException.check(!TextInput.containsControlCharacter(normalized, false),
                "Thread title must not contain control characters.");
        InvalidInputException.check(normalized.length() <= DiscussionThread.TITLE_MAX_LENGTH,
                "Thread title is too long.");

        return normalized;
    }
}
