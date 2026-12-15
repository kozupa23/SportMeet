package cz.osu.sportmeet.user.persistence.schema;

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.NullMarked;

/**
 * Database table and column identifiers for password reset tokens.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@UtilityClass
public class PasswordResetTokenSchema
{
    public static final String TABLE_NAME = "T_PASSWORD_RESET_TOKEN";
    public static final String ID = "ID";
    public static final String USER_ID = "USER_ID";
    public static final String TOKEN_HASH = "TOKEN_HASH";
    public static final String CREDENTIALS_VERSION = "CREDENTIALS_VERSION";
    public static final String CREATED_AT = "CREATED_AT";
    public static final String EXPIRES_AT = "EXPIRES_AT";
    public static final String CONSUMED_AT = "CONSUMED_AT";
}
