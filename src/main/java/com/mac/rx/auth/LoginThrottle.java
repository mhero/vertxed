package com.mac.rx.auth;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Counts failed logins per client and blocks a client for the rest of the window once it has
 * made too many, so passwords cannot be guessed at full speed. State is in memory (one instance).
 */
public class LoginThrottle {

    static final int MAX_TRACKED_CLIENTS = 10_000;

    private record Window(long start, int failures) {
    }

    private final int maxFailures;
    private final long windowMillis;
    private final LongSupplier clock;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public LoginThrottle() {
        this(5, Duration.ofMinutes(15), System::currentTimeMillis);
    }

    LoginThrottle(int maxFailures, Duration window, LongSupplier clock) {
        this.maxFailures = maxFailures;
        this.windowMillis = window.toMillis();
        this.clock = clock;
    }

    public boolean isBlocked(String client) {
        Window window = windows.get(client);
        if (window == null) {
            return false;
        }
        if (expired(window, clock.getAsLong())) {
            windows.remove(client, window);
            return false;
        }
        return window.failures() >= maxFailures;
    }

    public void recordFailure(String client) {
        long now = clock.getAsLong();
        if (windows.size() >= MAX_TRACKED_CLIENTS) {
            windows.values().removeIf(window -> expired(window, now));
        }
        windows.merge(client, new Window(now, 1), (old, fresh) ->
                expired(old, now) ? fresh : new Window(old.start(), old.failures() + 1));
    }

    public void recordSuccess(String client) {
        windows.remove(client);
    }

    public long retryAfterSeconds(String client) {
        Window window = windows.get(client);
        if (window == null) {
            return 0;
        }
        long left = window.start() + windowMillis - clock.getAsLong();
        return Math.max(1, (left + 999) / 1000);
    }

    private boolean expired(Window window, long now) {
        return now - window.start() >= windowMillis;
    }
}
