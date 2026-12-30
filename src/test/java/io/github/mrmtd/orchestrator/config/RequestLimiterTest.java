package io.github.mrmtd.orchestrator.config;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequestLimiterTest {

    private final TestClock clock = new TestClock(Instant.parse("2026-12-30T10:00:15Z"));

    @Test
    void limitsEachClientPerMinute() {
        var limiter = new RequestLimiter(2, 100, clock);

        assertThat(limiter.check("a").allowed()).isTrue();
        assertThat(limiter.check("a").allowed()).isTrue();
        assertThat(limiter.check("a").retryAfterSeconds()).isEqualTo(45);
        assertThat(limiter.check("b").allowed()).isTrue();

        clock.advance(Duration.ofSeconds(45));
        assertThat(limiter.check("a").allowed()).isTrue();
    }

    @Test
    void limitsAllClientsTogetherPerDay() {
        var limiter = new RequestLimiter(10, 2, clock);

        assertThat(limiter.check("a").allowed()).isTrue();
        assertThat(limiter.check("b").allowed()).isTrue();
        assertThat(limiter.check("c").message()).contains("daily limit");
        clock.advance(Duration.ofHours(1));
        assertThat(limiter.check("c").allowed()).isFalse();

        clock.advance(Duration.ofHours(13));
        assertThat(limiter.check("c").allowed()).isTrue();
    }

    @Test
    void refusedRequestsDoNotUseUpTheDay() {
        var limiter = new RequestLimiter(1, 2, clock);

        limiter.check("a");
        for (int i = 0; i < 50; i++) {
            assertThat(limiter.check("a").allowed()).isFalse();
        }
        assertThat(limiter.check("b").allowed()).isTrue();
    }

    @Test
    void rejectsLimitsBelowOne() {
        assertThatThrownBy(() -> new RequestLimiter(0, 1, clock)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RequestLimiter(1, 0, clock)).isInstanceOf(IllegalArgumentException.class);
    }

    private static final class TestClock extends Clock {
        private Instant now;

        TestClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
