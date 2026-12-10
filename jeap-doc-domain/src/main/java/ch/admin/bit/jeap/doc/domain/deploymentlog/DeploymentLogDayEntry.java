package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.LocalDate;

/**
 * One entry of the Deployment Log Service's index of deployment days.
 *
 * @param deployments the number reported by the index, or null when the count is unknown
 * @param etag the tag of the day, as the index lists it
 */
public record DeploymentLogDayEntry(LocalDate day, Integer deployments, String etag) {
}
