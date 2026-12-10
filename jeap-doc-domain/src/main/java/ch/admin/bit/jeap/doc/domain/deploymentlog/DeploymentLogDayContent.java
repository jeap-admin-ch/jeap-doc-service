package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.LocalDate;
import java.util.List;

/**
 * Every deployment of one day, as one answer of the Deployment Log Service.
 *
 * @param etag the {@code ETag} header of the day, verbatim
 */
public record DeploymentLogDayContent(LocalDate day, String etag, List<DeploymentLogDeployment> deployments) {
}
