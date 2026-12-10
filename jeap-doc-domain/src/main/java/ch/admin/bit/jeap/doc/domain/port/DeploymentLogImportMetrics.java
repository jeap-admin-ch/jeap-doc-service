package ch.admin.bit.jeap.doc.domain.port;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportOutcome;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportRun;

import java.time.Duration;

/**
 * What the deployment-log import reports about itself. What an operator alarms on is how long ago the hourly
 * run last succeeded.
 */
public interface DeploymentLogImportMetrics {

    /** Reports nothing, for a test that is not about the meters. */
    DeploymentLogImportMetrics NONE = new DeploymentLogImportMetrics() {

        @Override
        public void imported(DeploymentLogImportRun run, DeploymentLogImportOutcome outcome, Duration duration) {
            // nothing to report
        }

        @Override
        public void items(String item, String outcome, int count) {
            // nothing to report
        }
    };

    /** One run: how long it took and what it did. */
    void imported(DeploymentLogImportRun run, DeploymentLogImportOutcome outcome, Duration duration);

    /**
     * How many things a run stored, confirmed unchanged, removed or could not replicate.
     *
     * @param item    {@code resource}, {@code day} or {@code deployment}
     * @param outcome {@code stored}, {@code unchanged}, {@code removed} or {@code skipped}
     */
    void items(String item, String outcome, int count);
}
