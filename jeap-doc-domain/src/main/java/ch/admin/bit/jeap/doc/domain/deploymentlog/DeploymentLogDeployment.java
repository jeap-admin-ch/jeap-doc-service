package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Instant;
import java.time.LocalDate;

/**
 * One deployment or undeployment, as the Deployment Log Service delivers it.
 * <p>
 * The key columns are read off the payload so that a single deployment can be found, and a page can select by
 * system, environment and time, without parsing every stored body. The payload itself is kept as it arrived.
 *
 * @param externalId  the identifier the Deployment Log Service gives it, which links and the webhook name
 * @param day         the calendar day its start falls on, as the Deployment Log Service counts it
 * @param etag        its own entity tag, as the payload lists it
 * @param startedAt   when it started
 * @param content     the payload as it arrived
 */
public record DeploymentLogDeployment(String externalId, LocalDate day, String etag, String system,
                                      String component, String environment, Instant startedAt, byte[] content) {
}
