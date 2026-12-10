package ch.admin.bit.jeap.doc.domain.deploymentlog;

/**
 * What one run of the deployment-log import did.
 */
public enum DeploymentLogImportOutcome {

    /** Something was stored or removed. */
    CHANGED,

    /** Everything read was what is stored already. */
    UNCHANGED,

    /** Some of what was to be read could not be, and the rest was stored. The next run reads it again. */
    PARTIAL,

    /** Nothing could be read. What is stored is kept. */
    FAILED;

    /** Whether a run with this outcome counts as a success for the age of the last success. */
    public boolean isSuccess() {
        return this == CHANGED || this == UNCHANGED;
    }
}
