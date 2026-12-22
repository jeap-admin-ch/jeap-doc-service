package ch.admin.bit.jeap.doc.web.uiapi.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEntry;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogPaths;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogStages;

import java.time.Instant;
import java.util.List;

/**
 * The recent deployments of one stage, as its page reads them. Times are instants, which the page writes in the
 * zone the generated lists use, as the details page does. Links are relative to the site's root, so the page
 * resolves them against the site it is on and the answer names no site.
 *
 * @param total how many deployments the period has, of which {@code deployments} are the newest
 */
record DeploymentStageDto(String environment, long total, List<DeploymentDto> deployments) {

    /** @param links the pages of the site this deployment's system and component have, each null where none */
    record DeploymentDto(String externalId, boolean undeployment, String state, Instant startedAt, Instant endedAt,
                         String startedBy, String system, String component, List<String> deploymentTypes,
                         String version, LinksDto links) {
    }

    record LinksDto(String system, String component) {
    }

    static DeploymentStageDto of(DeploymentLogStages.Stage stage) {
        return new DeploymentStageDto(stage.environment(), stage.total(), stage.deployments().stream()
                .map(DeploymentStageDto::deploymentOf)
                .toList());
    }

    private static DeploymentDto deploymentOf(DeploymentLogStages.Row row) {
        DeploymentLogEntry entry = row.deployment();
        return new DeploymentDto(entry.externalId(), entry.undeployment(), entry.state(), entry.startedAt(),
                entry.endedAt(), entry.startedBy(), entry.system(), entry.component(), entry.deploymentTypes(),
                entry.version(), new LinksDto(relative(row.links().system()), relative(row.links().component())));
    }

    private static String relative(String path) {
        return path == null ? null : DeploymentLogPaths.relative(path);
    }
}
