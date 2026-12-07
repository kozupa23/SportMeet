package cz.osu.sportmeet.user.application;

import cz.osu.sportmeet.user.api.recovery.InvalidResetTokenException;
import org.jspecify.annotations.NullMarked;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Generates unpredictable recovery credentials and computes their storage digests.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public final class PasswordResetTokens
{
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordResetTokens()
    {
    }

    /**
     * Generates 256 bits of random entropy encoded as URL-safe base64.
     *
     * @return raw token to deliver to the user once
     */
    public static String generate()
    {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * Computes SHA-256 digest of a validated opaque token.
     *
     * @param token raw token
     * @return lowercase hexadecimal digest
     */
    public static String digest(String token)
    {
        if (!token.matches("[A-Za-z0-9_-]{43}"))
        {
            throw new InvalidResetTokenException();
        }

        try
        {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception)
        {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
