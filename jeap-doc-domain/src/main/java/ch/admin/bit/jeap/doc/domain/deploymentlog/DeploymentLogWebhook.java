package ch.admin.bit.jeap.doc.domain.deploymentlog;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

import static ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogNotification.forLog;

/**
 * What the Deployment Log Service's webhook call does: drops a repeated event ID, and otherwise asks for what
 * the call names to be read.
 * <p>
 * The call is a hint, not a contract: correctness never depends on it, because the hourly run reads the recent
 * days again and the full run every day.
 */
@Slf4j
@Service
public class DeploymentLogWebhook {

    /** How long an accepted event ID is remembered. */
    static final Duration RETENTION = Duration.ofDays(1);

    /** At most this many IDs are remembered: a day of a busy landscape's deployments, started and finished. */
    static final int CAPACITY = 100_000;

    private final DeploymentLogImportPickup pickup;
    private final RecentEventIds recent;
    private final Clock clock;

    public DeploymentLogWebhook(DeploymentLogImportPickup pickup, Clock clock) {
        this.pickup = pickup;
        this.clock = clock;
        this.recent = new RecentEventIds(RETENTION, CAPACITY, clock);
    }

    /**
     * @return whether this was a new event. The caller answers {@code 202} either way: the Deployment Log
     * Service does not have to tell a repeat from a first delivery.
     */
    public boolean notifyOf(DeploymentLogNotification notification) {
        String eventId = notification.eventId();
        boolean newEvent = recent.enqueueIfNew(eventId, () -> enqueue(notification));
        log.info("The deployment-log webhook reported the event {} ({} of {}): {}.", forLog(eventId),
                forLog(notification.type()), forLog(notification.externalId()),
                newEvent ? "received" : "already accepted, ignored");
        return newEvent;
    }

    private boolean enqueue(DeploymentLogNotification notification) {
        String eventId = notification.eventId();
        // Stamped here, where the call is received, for the webhook-to-publication metric. A call that cannot be
        // mapped asks for a full reconciliation, which is not measured.
        Optional<DeploymentLogImportScope> scope = notification.scope()
                .map(named -> named.notifiedAt(clock.instant()));
        if (scope.isEmpty()) {
            log.warn("The deployment-log webhook event {} of the type '{}' names no deployment, day or system this "
                     + "service can read. Everything is reconciled instead.", forLog(eventId), forLog(notification.type()));
        }
        // An event this instance can no longer import is not remembered, so a redelivery is not ignored.
        boolean queued = pickup.whenNotifiedByWebhook(scope);
        if (!queued) {
            log.debug("This instance is stopping; the deployment-log webhook event {} is not imported here.", forLog(eventId));
        }
        return queued;
    }
}
