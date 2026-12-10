package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * The event IDs of the webhook calls this instance accepted recently, to drop a repeated delivery.
 * <p>
 * This instance's own memory, bounded in time and in size: a repeat that reaches another instance, or arrives
 * after the instance restarted, is imported once more - which reads what it names conditionally, and is never
 * wrong.
 */
final class RecentEventIds {

    private final Duration retention;
    private final int capacity;
    private final Clock clock;

    /** In the order the IDs were accepted, so the oldest are dropped first. */
    private final LinkedHashMap<String, Instant> accepted = new LinkedHashMap<>();
    private final Set<String> inFlight = new HashSet<>();

    RecentEventIds(Duration retention, int capacity, Clock clock) {
        this.retention = retention;
        this.capacity = capacity;
        this.clock = clock;
    }

    boolean enqueueIfNew(String eventId, BooleanSupplier enqueue) {
        synchronized (this) {
            dropExpired();
            if (accepted.containsKey(eventId) || !inFlight.add(eventId)) {
                return false;
            }
        }
        boolean queued = false;
        try {
            queued = enqueue.getAsBoolean();
            return true;
        } finally {
            synchronized (this) {
                inFlight.remove(eventId);
                if (queued) {
                    remember(eventId);
                }
            }
        }
    }

    private void remember(String eventId) {
        accepted.put(eventId, clock.instant());
        while (accepted.size() > capacity) {
            Iterator<String> oldest = accepted.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
    }

    private void dropExpired() {
        Instant horizon = clock.instant().minus(retention);
        Iterator<Map.Entry<String, Instant>> entries = accepted.entrySet().iterator();
        while (entries.hasNext()) {
            if (entries.next().getValue().isAfter(horizon)) {
                return;
            }
            entries.remove();
        }
    }
}
