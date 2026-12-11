package ch.admin.bit.jeap.doc.web.uiapi.excerpts;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentExcerpt;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * The deployment excerpt as the pages read it. Times are written with the offset they carry, which is this
 * service's, so that a page prints them as the generated pages do; links are prefixed with the context path, so
 * that a page can follow them as they are.
 */
record DeploymentExcerptDto(List<ComponentDto> components) {

    record ComponentDto(String name, SystemDto system, String link, List<CurrentDto> current,
                        List<DeploymentDto> lastDeployments) {
    }

    record SystemDto(String name, String link) {
    }

    record CurrentDto(String environment, String version, String deployedAt, String state, String details) {
    }

    record DeploymentDto(String environment, String version, String startedAt, String state, boolean undeployment,
                         String details) {
    }

    static DeploymentExcerptDto of(DeploymentExcerpt excerpt, String contextPath) {
        return new DeploymentExcerptDto(excerpt.components().stream().map(component -> new ComponentDto(
                component.name(),
                new SystemDto(component.system().name(), link(contextPath, component.system().link())),
                link(contextPath, component.link()),
                component.current().stream().map(current -> new CurrentDto(current.environment(), current.version(),
                        time(current.deployedAt()), current.state(), link(contextPath, current.details()))).toList(),
                component.lastDeployments().stream().map(deployment -> new DeploymentDto(deployment.environment(),
                        deployment.version(), time(deployment.startedAt()), deployment.state(),
                        deployment.undeployment(), link(contextPath, deployment.details()))).toList())).toList());
    }

    private static String time(OffsetDateTime time) {
        return time == null ? null : time.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private static String link(String contextPath, String path) {
        return path == null ? null : contextPath + path;
    }
}
