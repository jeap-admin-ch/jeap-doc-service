package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Objects;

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

    @Override
    public boolean equals(Object other) {
        return other instanceof DeploymentLogDeployment deployment
                && Objects.equals(externalId, deployment.externalId)
                && Objects.equals(day, deployment.day)
                && Objects.equals(etag, deployment.etag)
                && Objects.equals(system, deployment.system)
                && Objects.equals(component, deployment.component)
                && Objects.equals(environment, deployment.environment)
                && Objects.equals(startedAt, deployment.startedAt)
                && Arrays.equals(content, deployment.content);
    }

    @Override
    public int hashCode() {
        return Objects.hash(externalId, day, etag, system, component, environment, startedAt, Arrays.hashCode(content));
    }

    @Override
    public String toString() {
        return "DeploymentLogDeployment[%d bytes]".formatted(content == null ? 0 : content.length);
    }
}
