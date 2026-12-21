package com.mac.rx.auth;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginThrottleTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final LoginThrottle throttle = new LoginThrottle(3, Duration.ofMinutes(10), now::get);

    @Test
    void blocksAfterTooManyFailures() {
        throttle.recordFailure("1.2.3.4");
        throttle.recordFailure("1.2.3.4");
        assertFalse(throttle.isBlocked("1.2.3.4"));

        throttle.recordFailure("1.2.3.4");
        assertTrue(throttle.isBlocked("1.2.3.4"));
    }

    @Test
    void clientsAreCountedSeparately() {
        for (int i = 0; i < 3; i++) {
            throttle.recordFailure("1.2.3.4");
        }

        assertTrue(throttle.isBlocked("1.2.3.4"));
        assertFalse(throttle.isBlocked("5.6.7.8"));
    }

    @Test
    void blockEndsWhenTheWindowIsOver() {
        for (int i = 0; i < 3; i++) {
            throttle.recordFailure("1.2.3.4");
        }
        now.addAndGet(Duration.ofMinutes(10).toMillis());

        assertFalse(throttle.isBlocked("1.2.3.4"));
    }

    @Test
    void successForgetsTheFailures() {
        throttle.recordFailure("1.2.3.4");
        throttle.recordFailure("1.2.3.4");
        throttle.recordSuccess("1.2.3.4");
        throttle.recordFailure("1.2.3.4");

        assertFalse(throttle.isBlocked("1.2.3.4"));
    }

    @Test
    void failuresAfterTheWindowStartAFreshCount() {
        throttle.recordFailure("1.2.3.4");
        throttle.recordFailure("1.2.3.4");
        now.addAndGet(Duration.ofMinutes(10).toMillis());
        throttle.recordFailure("1.2.3.4");

        assertFalse(throttle.isBlocked("1.2.3.4"));
    }

    @Test
    void tellsHowLongToWait() {
        for (int i = 0; i < 3; i++) {
            throttle.recordFailure("1.2.3.4");
        }
        now.addAndGet(Duration.ofMinutes(4).toMillis());

        assertEquals(6 * 60, throttle.retryAfterSeconds("1.2.3.4"));
    }
}
