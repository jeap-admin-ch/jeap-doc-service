package ch.admin.bit.jeap.doc.domain.deploymentlog;

/**
 * The three runs of the deployment-log import.
 */
public enum DeploymentLogImportRun {

    /** After a webhook call: only what the calls named. */
    SCOPED,

    /** On {@code import.cron}: the resources that are not days, and the days of the last {@code days-back} days. */
    HOURLY,

    /** On {@code import.full-cron}, and on the hourly schedule until a full run has completed: every day. */
    FULL
}
