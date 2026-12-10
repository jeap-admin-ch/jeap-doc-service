package ch.admin.bit.jeap.doc.domain.deploymentlog;

/**
 * How many deployments and undeployments one component had on one environment within a period.
 */
public record DeploymentLogActivity(String system, String component, String environment, long deployments) {
}
