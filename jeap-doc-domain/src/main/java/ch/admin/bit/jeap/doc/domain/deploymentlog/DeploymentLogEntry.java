package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * What a list shows of one deployment or undeployment.
 *
 * @param endedAt   null while it runs
 * @param version   the version deployed, or removed by an undeployment; null where none is known
 * @param jiraKeys  the issues its changelog names
 */
public record DeploymentLogEntry(String externalId, boolean undeployment, String state, Instant startedAt,
                                 Instant endedAt, String startedBy, String system, String component,
                                 String environment, List<String> deploymentTypes, String version,
                                 List<String> jiraKeys) {

    public DeploymentLogEntry {
        deploymentTypes = deploymentTypes == null ? List.of() : List.copyOf(deploymentTypes);
        jiraKeys = jiraKeys == null ? List.of() : List.copyOf(jiraKeys);
    }

    /** How long it took, null while it runs or where its end is before its start. */
    public Duration duration() {
        if (startedAt == null || endedAt == null || endedAt.isBefore(startedAt)) {
            return null;
        }
        return Duration.between(startedAt, endedAt);
    }
}
