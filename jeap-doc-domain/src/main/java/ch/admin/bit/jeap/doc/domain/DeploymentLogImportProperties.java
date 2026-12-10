package ch.admin.bit.jeap.doc.domain;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * When and how much of the Deployment Log Service is imported.
 * <p>
 * The upstream itself is configured in {@code jeap.doc.deploymentlog.url} and {@code .client-registration},
 * which belong to the adapter that calls it - the same split {@code GovernanceImportProperties} makes. The import
 * also runs on every webhook call, so the schedules are the safety net: they find what a lost call left out, and
 * what no call reports - a rename, a merge, data retention.
 */
@Data
@ConfigurationProperties("jeap.doc.deploymentlog.import")
public class DeploymentLogImportProperties {

    /**
     * The hourly run: every resource that is not a day, and the days of the last {@link #daysBack} days. A cron
     * expression in the time zone of this service; <b>empty means never</b>.
     */
    private String cron = "0 15 * * * *";

    /**
     * The full reconciliation: the same over every day, for what changes on older days. A cron expression;
     * <b>empty disables this schedule</b>. The hourly job also runs it until a full run has completed with nothing failed.
     */
    private String fullCron = "0 30 2 * * *";

    /** How many days back from today the hourly run reads. */
    private int daysBack = 90;

    /** How many days are read at the same time. Small, so that a full run does not load the upstream. */
    private int dayConcurrency = 4;

    /**
     * How long to wait before reading a deployment once more, when it did not carry the tag the webhook call
     * named. The Deployment Log Service reads from its read replica, which lags its writer slightly.
     */
    private Duration replicaLagPause = Duration.ofSeconds(1);

    /** Refuses values that cannot work, naming the property. */
    public void check() {
        if (daysBack < 1) {
            throw new IllegalStateException(
                    "jeap.doc.deploymentlog.import.days-back must be at least 1, but is %d.".formatted(daysBack));
        }
        if (dayConcurrency < 1 || dayConcurrency > 16) {
            throw new IllegalStateException(("jeap.doc.deploymentlog.import.day-concurrency must be between 1 and "
                                             + "16, but is %d.").formatted(dayConcurrency));
        }
        if (replicaLagPause == null || replicaLagPause.isNegative()) {
            throw new IllegalStateException(
                    "jeap.doc.deploymentlog.import.replica-lag-pause must not be negative.");
        }
    }
}
