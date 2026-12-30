package io.github.mrmtd.orchestrator.config;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;

/**
 * Counts requests in memory: a limit per client per minute, and a limit for everyone per UTC day.
 *
 * <p>The daily limit is what caps OpenAI spending, since it holds even if a caller changes address.
 * Counts are per instance and start again when the app restarts.
 */
class RequestLimiter {

    /** Zero when the request may go ahead, otherwise how long to wait. */
    record Decision(long retryAfterSeconds, String message) {
        static final Decision ALLOWED = new Decision(0, null);

        boolean allowed() {
            return retryAfterSeconds == 0;
        }
    }

    private final int perMinute;
    private final int perDay;
    private final Clock clock;
    private final Map<String, Integer> clientCounts = new HashMap<>();
    private Instant minute = Instant.EPOCH;
    private Instant day = Instant.EPOCH;
    private int dayCount;

    RequestLimiter(int perMinute, int perDay, Clock clock) {
        if (perMinute < 1 || perDay < 1) {
            throw new IllegalArgumentException("Rate limits must be at least 1");
        }
        this.perMinute = perMinute;
        this.perDay = perDay;
        this.clock = clock;
    }

    synchronized Decision check(String client) {
        Instant now = clock.instant();
        Instant currentMinute = now.truncatedTo(ChronoUnit.MINUTES);
        Instant currentDay = now.truncatedTo(ChronoUnit.DAYS);
        if (!currentMinute.equals(minute)) {
            minute = currentMinute;
            clientCounts.clear();
        }
        if (!currentDay.equals(day)) {
            day = currentDay;
            dayCount = 0;
        }
        // Checked first, so the map never holds more clients than the daily limit.
        if (dayCount >= perDay) {
            return new Decision(secondsUntil(now, day.plus(1, ChronoUnit.DAYS)),
                    "This demo has reached its daily limit. Please try again tomorrow.");
        }
        int count = clientCounts.getOrDefault(client, 0);
        if (count >= perMinute) {
            return new Decision(secondsUntil(now, minute.plus(1, ChronoUnit.MINUTES)),
                    "Too many requests. Please wait a minute and try again.");
        }
        clientCounts.put(client, count + 1);
        dayCount++;
        return Decision.ALLOWED;
    }

    private static long secondsUntil(Instant now, Instant end) {
        return Math.max(1, ChronoUnit.SECONDS.between(now, end));
    }
}
