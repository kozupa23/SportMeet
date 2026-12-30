package cz.osu.sportmeet.discussion.application;

import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.common.application.TextInput;
import cz.osu.sportmeet.discussion.persistence.entity.DiscussionComment;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * User rules of a comment text. The text is plain: HTML is neither interpreted nor removed.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
final class CommentContent
{
    private CommentContent()
    {
    }

    /**
     * Strips surrounding whitespace and validates the submitted text. Line breaks and tabs inside are kept.
     * The length is measured in UTF-16 code units, so most emoji count as two characters.
     *
     * @param content submitted text, or null when it was not sent
     * @return text ready to be stored
     * @throws InvalidInputException if the text is missing, blank, too long or contains control characters other
     *                               than line breaks and tabs
     * @author Radek Smiga
     * @since 0.1.0
     */
    static String normalize(@Nullable String content)
    {
        if (content == null)
        {
            throw new InvalidInputException("Comment content is required.");
        }
        String normalized = content.strip();
        InvalidInputException.check(TextInput.hasVisibleCharacter(normalized), "Comment content must not be blank.");
        InvalidInputException.check(!TextInput.containsControlCharacter(normalized, true),
                "Comment content must not contain control characters.");
        InvalidInputException.check(normalized.length() <= DiscussionComment.CONTENT_MAX_LENGTH,
                "Comment content is too long.");

        return normalized;
    }
}
