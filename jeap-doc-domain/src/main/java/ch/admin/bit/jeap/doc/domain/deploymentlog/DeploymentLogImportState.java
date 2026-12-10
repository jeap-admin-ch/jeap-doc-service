package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Instant;

/**
 * What the last run of one kind did: what a status endpoint reports, and what the age of the last success is
 * measured from.
 *
 * @param deploymentCount how many deployments were stored when the run ended
 * @param lastSuccessCount how many deployments were stored at the last success, null if unknown
 * @param lastAttemptAt   when a run last ended, successful or not, null if none ever has
 * @param lastSuccessAt   when a run last succeeded, null if none ever has
 * @param lastCompleteAt  when a run last ended with nothing failed, null if none ever has. Unlike a success, it
 *                        allows skipped items: what the upstream delivers unusably is skipped every time, and must
 *                        not keep a run from ever counting as complete
 * @param lastOutcome     what the last run did, null if none ever has
 * @param failureReason   why the last run did not succeed, null if it did
 */
public record DeploymentLogImportState(DeploymentLogImportRun run, long deploymentCount, Long lastSuccessCount,
                                       Instant lastAttemptAt, Instant lastSuccessAt, Instant lastCompleteAt,
                                       DeploymentLogImportOutcome lastOutcome, String failureReason) {

    /** The state of a run that has never happened. */
    public static DeploymentLogImportState none(DeploymentLogImportRun run) {
        return new DeploymentLogImportState(run, 0, null, null, null, null, null, null);
    }

    /**
     * The state after one more run.
     *
     * @param complete whether nothing failed in the run - see {@code lastCompleteAt}
     */
    public DeploymentLogImportState finished(long count, Instant now, DeploymentLogImportOutcome outcome,
                                             boolean complete, String reason) {
        Long successfulCount = outcome.isSuccess() ? Long.valueOf(count) : lastSuccessCount;
        return new DeploymentLogImportState(run, count, successfulCount, now,
                outcome.isSuccess() ? now : lastSuccessAt, complete ? now : lastCompleteAt, outcome, reason);
    }

    public boolean hasEverSucceeded() {
        return lastSuccessAt != null;
    }

    public boolean hasEverCompleted() {
        return lastCompleteAt != null;
    }
}
