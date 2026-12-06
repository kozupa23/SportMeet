package cz.osu.sportmeet.group.api;

import cz.osu.sportmeet.group.persistence.entity.Group;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests mapping of group failures to Problem Details responses.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class GroupExceptionHandlerTest
{
    @Test
    void concurrencyFailureIsConflict()
    {
        ResponseEntity<ProblemDetail> response = new GroupExceptionHandler()
                .concurrencyFailure(new ObjectOptimisticLockingFailureException(Group.class, 1L));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        ProblemDetail body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.getTitle()).isEqualTo("Group modified concurrently");
        assertThat(body.getDetail()).isEqualTo("The group was changed in the meantime. Reload it and try again.");
    }
}
