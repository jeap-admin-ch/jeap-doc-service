package ch.admin.bit.jeap.doc.domain.deploymentlog;

/**
 * How the version of a component on one stage compares with the next non-development stage, as the Deployment Log
 * Service marks it.
 */
public enum DeploymentLogDrift {

    /** Every non-development environment runs the same version. */
    CONSISTENT,

    /** The next stage runs a lower version: this one is not promoted yet. */
    LOWER_NEXT_STAGE,

    /** The next stage does not run the component. */
    MISSING_NEXT_STAGE,

    /** Not marked. */
    NONE
}
