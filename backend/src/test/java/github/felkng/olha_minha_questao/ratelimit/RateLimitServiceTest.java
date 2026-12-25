package github.felkng.olha_minha_questao.ratelimit;

import github.felkng.olha_minha_questao.exception.RateLimitExceededException;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

class RateLimitServiceTest {

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void advanceSeconds(long seconds) {
            this.current = this.current.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    @Test
    void allowsFirstRequestAndBlocksSecondWithinWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T12:00:00Z"));
        RateLimitService service = new RateLimitService(true, 1, 30, clock);

        assertDoesNotThrow(() -> service.checkAndConsume(RateLimitAction.AI_HINT, 10L, "203.0.113.10"));

        clock.advanceSeconds(10);
        RateLimitExceededException ex = assertThrows(
                RateLimitExceededException.class,
                () -> service.checkAndConsume(RateLimitAction.AI_HINT, 10L, "203.0.113.10")
        );
        assertEquals(20L, ex.getRetryAfterSeconds());
        assertTrue(ex.getMessage().contains("20 segundos"));

        clock.advanceSeconds(20);
        assertDoesNotThrow(() -> service.checkAndConsume(RateLimitAction.AI_HINT, 10L, "203.0.113.10"));
    }

    @Test
    void blocksSameUserFromDifferentIp() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T12:00:00Z"));
        RateLimitService service = new RateLimitService(true, 1, 30, clock);

        assertDoesNotThrow(() -> service.checkAndConsume(RateLimitAction.AI_REVIEW_MISTAKE, 7L, "198.51.100.1"));

        clock.advanceSeconds(10);
        assertThrows(
                RateLimitExceededException.class,
                () -> service.checkAndConsume(RateLimitAction.AI_REVIEW_MISTAKE, 7L, "198.51.100.2")
        );
    }

    @Test
    void blocksSameIpFromDifferentUserWithoutConsumingSecondUserQuota() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T12:00:00Z"));
        RateLimitService service = new RateLimitService(true, 1, 30, clock);

        // User 1 consumes IP 198.51.100.1
        assertDoesNotThrow(() -> service.checkAndConsume(RateLimitAction.EXAM_IMPORT, 1L, "198.51.100.1"));

        // User 2 on the same IP is blocked by IP limit
        clock.advanceSeconds(5);
        assertThrows(
                RateLimitExceededException.class,
                () -> service.checkAndConsume(RateLimitAction.EXAM_IMPORT, 2L, "198.51.100.1")
        );

        // User 2's own quota must NOT have been consumed by the rejected request
        assertDoesNotThrow(() -> service.checkAndConsume(RateLimitAction.EXAM_IMPORT, 2L, "198.51.100.99"));
    }

    @Test
    void enforcesIpLimitWhenUserIsAnonymous() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T12:00:00Z"));
        RateLimitService service = new RateLimitService(true, 1, 30, clock);

        assertDoesNotThrow(() -> service.checkAndConsume(RateLimitAction.AI_GRADE_DISCURSIVE, null, "192.0.2.55"));

        clock.advanceSeconds(12);
        RateLimitExceededException ex = assertThrows(
                RateLimitExceededException.class,
                () -> service.checkAndConsume(RateLimitAction.AI_GRADE_DISCURSIVE, null, "192.0.2.55")
        );
        assertEquals(18L, ex.getRetryAfterSeconds());
    }

    @Test
    void keepsActionsIndependent() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T12:00:00Z"));
        RateLimitService service = new RateLimitService(true, 1, 30, clock);

        assertDoesNotThrow(() -> service.checkAndConsume(RateLimitAction.EXAM_IMPORT, 5L, "203.0.113.5"));
        assertDoesNotThrow(() -> service.checkAndConsume(RateLimitAction.AI_HINT, 5L, "203.0.113.5"));
        assertDoesNotThrow(() -> service.checkAndConsume(RateLimitAction.AI_REVIEW_MISTAKE, 5L, "203.0.113.5"));
        assertDoesNotThrow(() -> service.checkAndConsume(RateLimitAction.AI_GRADE_DISCURSIVE, 5L, "203.0.113.5"));

        assertThrows(
                RateLimitExceededException.class,
                () -> service.checkAndConsume(RateLimitAction.AI_HINT, 5L, "203.0.113.5")
        );
    }

    @Test
    void doesNothingWhenDisabled() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T12:00:00Z"));
        RateLimitService service = new RateLimitService(false, 1, 60, clock);

        assertDoesNotThrow(() -> service.checkAndConsume(RateLimitAction.AI_HINT, 1L, "127.0.0.1"));
        assertDoesNotThrow(() -> service.checkAndConsume(RateLimitAction.AI_HINT, 1L, "127.0.0.1"));
    }

    @Test
    void clientIpResolverExtractsForwardedRealAndRemoteIp() {
        ClientIpResolver resolver = new ClientIpResolver();

        HttpServletRequest reqXff = Mockito.mock(HttpServletRequest.class);
        when(reqXff.getHeader("X-Forwarded-For")).thenReturn("203.0.113.7, 10.0.0.1");
        assertEquals("203.0.113.7", resolver.resolve(reqXff));

        HttpServletRequest reqRealIp = Mockito.mock(HttpServletRequest.class);
        when(reqRealIp.getHeader("X-Real-IP")).thenReturn("198.51.100.42");
        assertEquals("198.51.100.42", resolver.resolve(reqRealIp));

        HttpServletRequest reqIpv6Loopback = Mockito.mock(HttpServletRequest.class);
        when(reqIpv6Loopback.getRemoteAddr()).thenReturn("0:0:0:0:0:0:0:1");
        assertEquals("127.0.0.1", resolver.resolve(reqIpv6Loopback));
    }
}
