package cz.osu.sportmeet.discussion.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.application.InvalidInputException;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Position in the comments of a thread, ordered from the newest ({@code CREATED_AT DESC, ID DESC}). The client
 * receives it as opaque text and sends it back to get the next, older page.
 *
 * @param createdAt creation time of the last comment of the previous page
 * @param commentId identifier of that comment
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record CommentCursor(OffsetDateTime createdAt, Long commentId)
{
    private static final OffsetDateTime START_TIME = OffsetDateTime.of(9999, 12, 31, 23, 59, 59, 0, ZoneOffset.UTC);
    private static final Pattern FORMAT = Pattern.compile("([0-9]+):([0-9]+)");
    private static final String INVALID_MESSAGE = "Cursor is invalid.";

    /**
     * Checks that both parts are present.
     */
    public CommentCursor
    {
        Preconditions.checkNotNull(createdAt, "createdAt must not be null");
        Preconditions.checkNotNull(commentId, "commentId must not be null");
    }

    /**
     * Returns the cursor before all comments, so the first page and the following pages use the same query.
     *
     * @return cursor positioned at the newest possible comment
     * @since 0.1.0
     */
    public static CommentCursor start()
    {
        return new CommentCursor(START_TIME, Long.MAX_VALUE);
    }

    /**
     * Reads a cursor sent by the client. A missing or blank value means the start.
     *
     * @param value text of the cursor, may be {@code null}
     * @return the decoded cursor
     * @throws InvalidInputException if the text is not a valid cursor
     * @since 0.1.0
     */
    public static CommentCursor decode(@Nullable String value)
    {
        if (value == null || value.isBlank())
        {
            return start();
        }

        String text;
        try
        {
            text = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
        }
        catch (IllegalArgumentException e)
        {
            throw new InvalidInputException(INVALID_MESSAGE);
        }

        Matcher matcher = FORMAT.matcher(text);
        if (!matcher.matches())
        {
            throw new InvalidInputException(INVALID_MESSAGE);
        }

        long micros;
        long commentId;
        try
        {
            micros = Long.parseLong(matcher.group(1));
            commentId = Long.parseLong(matcher.group(2));
        }
        catch (NumberFormatException e)
        {
            throw new InvalidInputException(INVALID_MESSAGE);
        }

        // Checking the upper bound before converting keeps the Instant and OffsetDateTime inside their range.
        InvalidInputException.check(micros <= micros(START_TIME) && commentId >= 1, INVALID_MESSAGE);

        Instant instant = Instant.EPOCH.plus(micros, ChronoUnit.MICROS);
        return new CommentCursor(OffsetDateTime.ofInstant(instant, ZoneOffset.UTC), commentId);
    }

    /**
     * Encodes the cursor as {@code <microseconds since epoch>:<id>} in Base64 URL without padding.
     *
     * @return opaque text of the cursor
     * @since 0.1.0
     */
    public String encode()
    {
        String text = micros(createdAt) + ":" + commentId;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private static long micros(OffsetDateTime time)
    {
        return ChronoUnit.MICROS.between(Instant.EPOCH, time.toInstant());
    }
}
