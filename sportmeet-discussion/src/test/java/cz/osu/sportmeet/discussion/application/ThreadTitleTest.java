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
 * Rules of a discussion thread title.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class ThreadTitleTest
{
    @Test
    void surroundingWhitespaceIsRemoved()
    {
        assertThat(ThreadTitle.normalize("  Doprava\t\n")).isEqualTo("Doprava");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Příliš žluťoučký kůň", "Kdo veze míč? 🏐", "a", "<b>Doprava</b>"})
    void validTitlesAreKept(String title)
    {
        assertThat(ThreadTitle.normalize(title)).isEqualTo(title);
    }

    @Test
    void missingTitleIsRejected()
    {
        assertRejected(null, "Thread title is required.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t\t", "\n\r\n", "\u00A0", "\u200B", "\u0000"})
    void titleWithoutVisibleCharacterIsRejected(String title)
    {
        assertRejected(title, "Thread title must not be blank.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"a\tb", "a\nb", "a\u0000b"})
    void controlCharacterInsideIsRejected(String title)
    {
        assertRejected(title, "Thread title must not contain control characters.");
    }

    @Test
    void lengthIsLimitedAfterStripping()
    {
        String longest = "x".repeat(150);

        assertThat(ThreadTitle.normalize(longest)).isEqualTo(longest);
        assertThat(ThreadTitle.normalize("  " + longest + "  ")).isEqualTo(longest);
        assertRejected("x".repeat(151), "Thread title is too long.");
    }

    @Test
    void emojiCountAsTwoCharacters()
    {
        String longest = "🏐".repeat(75);

        assertThat(ThreadTitle.normalize(longest)).isEqualTo(longest);
        assertRejected("🏐".repeat(76), "Thread title is too long.");
    }

    private static void assertRejected(@Nullable String title, String message)
    {
        assertThatThrownBy(() -> ThreadTitle.normalize(title))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage(message);
    }
}
