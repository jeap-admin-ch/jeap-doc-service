package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.LocalDate;

/**
 * A day of deployments as stored: the day, the tag its deployments were stored under, and how many there are.
 *
 * @param etag null when the day is stale - a webhook call reported a change on it, so the next hourly run reads
 *             it again whatever the index says
 */
public record DeploymentLogDay(LocalDate day, String etag, int deploymentCount) {
}
