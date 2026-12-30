package cz.osu.sportmeet.discussion.application;

import cz.osu.sportmeet.common.application.InvalidInputException;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Rules of a comment text.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class CommentContentTest
{
    @Test
    void surroundingWhitespaceIsRemoved()
    {
        assertThat(CommentContent.normalize(" \n Kde je sraz?\t\n")).isEqualTo("Kde je sraz?");
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "Příliš žluťoučký kůň 🏐", "první\n\n  druhý\r\n\ttřetí", "<script>alert(1)</script>"})
    void validTextIsKept(String content)
    {
        assertThat(CommentContent.normalize(content)).isEqualTo(content);
    }

    @Test
    void missingTextIsRejected()
    {
        assertRejected(null, "Comment content is required.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t\t", "\n\r\n", "\u00A0", "\u200B", "\u0000"})
    void textWithoutVisibleCharacterIsRejected(String content)
    {
        assertRejected(content, "Comment content must not be blank.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"a\u0000b", "a\u0000", "a\u001Bb"})
    void controlCharacterIsRejected(String content)
    {
        assertRejected(content, "Comment content must not contain control characters.");
    }

    @Test
    void lengthIsLimitedAfterStripping()
    {
        String longest = "x".repeat(2000);

        assertThat(CommentContent.normalize(longest)).isEqualTo(longest);
        assertThat(CommentContent.normalize("  " + longest + "\n")).isEqualTo(longest);
        assertRejected("x".repeat(2001), "Comment content is too long.");
    }

    @Test
    void emojiCountAsTwoCharacters()
    {
        String longest = "🏐".repeat(1000);

        assertThat(CommentContent.normalize(longest)).isEqualTo(longest);
        assertRejected("🏐".repeat(1001), "Comment content is too long.");
    }

    private static void assertRejected(@Nullable String content, String message)
    {
        assertThatThrownBy(() -> CommentContent.normalize(content))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage(message);
    }
}
