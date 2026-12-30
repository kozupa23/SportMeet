package cz.osu.sportmeet.discussion.application;

import cz.osu.sportmeet.common.application.InvalidInputException;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests the text form of the cursor that points to a page of comments.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class CommentCursorTest
{
    private static final String INVALID = "Cursor is invalid.";

    @Test
    void roundTripKeepsMicroseconds()
    {
        CommentCursor cursor = new CommentCursor(OffsetDateTime.parse("2026-12-20T17:06:00.123456Z"), 41L);

        String value = cursor.encode();

        assertThat(CommentCursor.decode(value)).isEqualTo(cursor);
        assertThat(value).matches("[A-Za-z0-9_-]+");
    }

    @Test
    void offsetDoesNotChangeTheCursor()
    {
        CommentCursor utc = new CommentCursor(OffsetDateTime.parse("2026-12-20T17:06:00.123456Z"), 41L);
        CommentCursor plusOne = new CommentCursor(OffsetDateTime.parse("2026-12-20T18:06:00.123456+01:00"), 41L);

        assertThat(plusOne.encode()).isEqualTo(utc.encode());
    }

    @Test
    void missingOrBlankCursorStartsFromTheNewest()
    {
        assertThat(CommentCursor.decode(null)).isEqualTo(CommentCursor.start());
        assertThat(CommentCursor.decode("")).isEqualTo(CommentCursor.start());
        assertThat(CommentCursor.decode("  ")).isEqualTo(CommentCursor.start());
    }

    @Test
    void notBase64IsRejected()
    {
        assertThatThrownBy(() -> CommentCursor.decode("%%%"))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage(INVALID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1:2:3", "1:", "x:1", "99999999999999999999:1"})
    void malformedCursorsAreRejected(String text)
    {
        assertThatThrownBy(() -> CommentCursor.decode(encoded(text)))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage(INVALID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1:5", "9223372036854775807:5", "1:0", "1:-3"})
    void outOfRangeValuesAreRejected(String text)
    {
        assertThatThrownBy(() -> CommentCursor.decode(encoded(text)))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage(INVALID);
    }

    private static String encoded(String text)
    {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
