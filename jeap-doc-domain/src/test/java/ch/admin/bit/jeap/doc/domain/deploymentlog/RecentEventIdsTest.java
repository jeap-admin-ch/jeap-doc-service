package ch.admin.bit.jeap.doc.domain.deploymentlog;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class RecentEventIdsTest {

    private final MovableClock clock = new MovableClock(Instant.parse("2026-12-10T10:00:00Z"));

    @Test
    void enqueueIfNew_withinRetention_thenItIsSkipped() {
        RecentEventIds ids = new RecentEventIds(Duration.ofDays(1), 10, clock);
        ids.enqueueIfNew("a", () -> true);

        clock.now = clock.now.plus(Duration.ofHours(23));

        assertThat(ids.enqueueIfNew("a", () -> true)).isFalse();
    }

    @Test
    void enqueueIfNew_afterRetention_thenItIsAcceptedAgain() {
        RecentEventIds ids = new RecentEventIds(Duration.ofDays(1), 10, clock);
        ids.enqueueIfNew("a", () -> true);

        clock.now = clock.now.plus(Duration.ofHours(25));

        assertThat(ids.enqueueIfNew("a", () -> true)).isTrue();
    }

    @Test
    void enqueueIfNew_whenFull_thenTheOldestIsForgotten() {
        RecentEventIds ids = new RecentEventIds(Duration.ofDays(1), 2, clock);
        ids.enqueueIfNew("a", () -> true);
        ids.enqueueIfNew("b", () -> true);
        ids.enqueueIfNew("c", () -> true);

        assertThat(ids.enqueueIfNew("b", () -> true)).isFalse();
        assertThat(ids.enqueueIfNew("c", () -> true)).isFalse();
        assertThat(ids.enqueueIfNew("a", () -> true)).isTrue();
    }

    private static final class MovableClock extends Clock {

        private Instant now;

        private MovableClock(Instant now) {
            this.now = now;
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
            return now;
        }
    }
}
