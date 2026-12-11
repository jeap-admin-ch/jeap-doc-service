package ch.admin.bit.jeap.doc.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogCurrentState;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDetails;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDrift;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEntry;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEnvironments;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssueLink;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssues;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSystems;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogVersionFlows;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Turns what the deployment-log import stored into what a page is written from.
 * <p>
 * This is the only place that reads the bodies the import stored unparsed - see
 * {@link DeploymentLogUpstreamAdapter}. A malformed body is logged and left out rather than failing the build.
 * A malformed value inside a readable body - a time or duration that does not parse, a marking this service does
 * not know - is read as unknown, so that one odd value does not take its whole system off the site.
 */
@Slf4j
@RequiredArgsConstructor
class DeploymentLogResourceContentAdapter implements DeploymentLogResourceContent {

    private final JsonMapper json;

    @Override
    public Optional<DeploymentLogEnvironments> environments(byte[] content) {
        return read(content, ContentDtos.EnvironmentsDto.class, "environments", dto -> new DeploymentLogEnvironments(
                listOf(dto.environments()).stream()
                        .filter(environment -> hasText(environment.name()))
                        .map(environment -> new DeploymentLogEnvironments.Environment(environment.name(),
                                environment.stagingOrder() == null ? Integer.MAX_VALUE : environment.stagingOrder(),
                                Boolean.TRUE.equals(environment.development()),
                                Boolean.TRUE.equals(environment.productive())))
                        .toList(),
                dto.versionFlowStart(), dto.versionFlowEnd()));
    }

    @Override
    public Optional<DeploymentLogSystems> systems(byte[] content) {
        return read(content, ContentDtos.SystemsDto.class, "systems index", dto -> new DeploymentLogSystems(
                listOf(dto.systems()).stream()
                        .filter(system -> hasText(system.name()))
                        .map(system -> new DeploymentLogSystems.SystemEntry(system.name(), system.group(),
                                listOf(system.aliases()).stream().filter(Objects::nonNull).toList(),
                                listOf(system.components()).stream()
                                        .filter(component -> hasText(component.name()))
                                        .map(component -> new DeploymentLogSystems.ComponentEntry(
                                                component.name(), component.active()))
                                        .toList()))
                        .toList()));
    }

    @Override
    public Optional<DeploymentLogCurrentState> currentState(byte[] content) {
        return read(content, ContentDtos.CurrentStateDto.class, "current state", dto -> new DeploymentLogCurrentState(
                dto.system(),
                listOf(dto.components()).stream()
                        .filter(component -> hasText(component.name()))
                        .map(component -> new DeploymentLogCurrentState.Component(component.name(),
                                component.active(),
                                listOf(component.environments()).stream()
                                        .filter(cell -> hasText(cell.environment()))
                                        .map(cell -> new DeploymentLogCurrentState.Cell(cell.environment(),
                                                cell.version(), instantOf(cell.deployedAt()), cell.externalId(),
                                                driftOf(cell.drift())))
                                        .toList()))
                        .toList()));
    }

    @Override
    public Optional<DeploymentLogVersionFlows> versionFlows(byte[] content) {
        return read(content, ContentDtos.VersionFlowsDto.class, "version flows", dto -> new DeploymentLogVersionFlows(
                dto.system(),
                listOf(dto.components()).stream()
                        .filter(component -> hasText(component.name()))
                        .map(component -> new DeploymentLogVersionFlows.Component(component.name(),
                                listOf(component.versions()).stream()
                                        .filter(version -> hasText(version.name()))
                                        .map(DeploymentLogResourceContentAdapter::versionOf)
                                        .toList()))
                        .toList()));
    }

    @Override
    public Optional<List<String>> jiraProjects(byte[] content) {
        return read(content, ContentDtos.JiraProjectsDto.class, "Jira projects index",
                dto -> listOf(dto.projects()).stream()
                        .map(ContentDtos.JiraProjectDto::key)
                        .filter(DeploymentLogResourceContentAdapter::hasText)
                        .toList());
    }

    @Override
    public Optional<DeploymentLogJiraIssues> jiraIssues(byte[] content) {
        return read(content, ContentDtos.JiraIssuesDto.class, "Jira issues", dto -> new DeploymentLogJiraIssues(
                dto.project(),
                listOf(dto.issues()).stream()
                        .filter(issue -> hasText(issue.key()))
                        .map(issue -> new DeploymentLogJiraIssues.Issue(issue.key(), issue.url(),
                                issue.status() == null ? null : issue.status().reached(),
                                issue.status() == null ? null : issue.status().failedHigher(),
                                issue.latestDeployment() == null || !hasText(issue.latestDeployment().externalId())
                                        ? null
                                        : new DeploymentLogJiraIssues.LatestDeployment(
                                                issue.latestDeployment().externalId(),
                                                instantOf(issue.latestDeployment().startedAt())),
                                listOf(issue.deployments()).stream().filter(Objects::nonNull).toList()))
                        .toList()));
    }

    @Override
    public Optional<DeploymentLogEntry> entry(byte[] content) {
        return read(content, ContentDtos.DeploymentDto.class, "deployment", dto -> new DeploymentLogEntry(
                dto.externalId(),
                "UNDEPLOYMENT".equals(dto.kind()),
                dto.state(),
                instantOf(dto.startedAt()),
                instantOf(dto.endedAt()),
                dto.startedBy(),
                dto.system(),
                dto.component(),
                dto.environment(),
                listOf(dto.deploymentTypes()).stream().filter(Objects::nonNull).toList(),
                dto.version() == null ? null : dto.version().name(),
                dto.changelog() == null ? List.of() : listOf(dto.changelog().jiraIssues()).stream()
                        .map(ContentDtos.JiraIssueDto::key)
                        .filter(DeploymentLogResourceContentAdapter::hasText)
                        .toList()));
    }

    @Override
    public Optional<DeploymentLogDetails.Deployment> details(byte[] content) {
        return read(content, ContentDtos.DeploymentDetailsDto.class, "deployment",
                dto -> new DeploymentLogDetails.Deployment(dto.externalId(), dto.kind(), dto.state(), dto.message(),
                        instantOf(dto.startedAt()), instantOf(dto.endedAt()), dto.startedBy(), dto.system(),
                        dto.component(), dto.environment(), dto.sequence(),
                        listOf(dto.deploymentTypes()).stream().filter(Objects::nonNull).toList(),
                        versionOf(dto.version()), targetOf(dto.target()), remedyChangeOf(dto.remedyChange()),
                        linksOf(dto.links()), linksOf(dto.buildJobLinks()), propertiesOf(dto.properties()),
                        changelogOf(dto.changelog())));
    }

    private static DeploymentLogDetails.Version versionOf(ContentDtos.DetailsVersionDto version) {
        if (version == null) {
            return null;
        }
        ContentDtos.DeploymentUnitDto unit = version.deploymentUnit();
        DeploymentLogDetails.DeploymentUnit deploymentUnit = unit == null ? null
                : new DeploymentLogDetails.DeploymentUnit(unit.type(), unit.coordinates(), unit.artifactRepositoryUrl());
        return new DeploymentLogDetails.Version(version.name(), version.versionControlUrl(), deploymentUnit);
    }

    private static DeploymentLogDetails.Target targetOf(ContentDtos.TargetDto target) {
        return target == null ? null : new DeploymentLogDetails.Target(target.type(), target.url(), target.details());
    }

    private static DeploymentLogDetails.RemedyChange remedyChangeOf(ContentDtos.RemedyChangeDto change) {
        return change == null || !hasText(change.id()) ? null
                : new DeploymentLogDetails.RemedyChange(change.id(), change.url());
    }

    private static DeploymentLogDetails.Changelog changelogOf(ContentDtos.DetailsChangelogDto changelog) {
        if (changelog == null) {
            return null;
        }
        return new DeploymentLogDetails.Changelog(changelog.comment(), changelog.comparedToVersion(),
                listOf(changelog.jiraIssues()).stream()
                        .filter(issue -> issue != null && hasText(issue.key()))
                        .map(issue -> new DeploymentLogJiraIssueLink(issue.key(), issue.url()))
                        .toList());
    }

    private static List<DeploymentLogDetails.Link> linksOf(List<ContentDtos.LinkDto> links) {
        return listOf(links).stream()
                .filter(link -> link != null && (hasText(link.label()) || hasText(link.url())))
                .map(link -> new DeploymentLogDetails.Link(link.label(), link.url()))
                .toList();
    }

    /** Text, numbers and booleans as text; a property without a key or with a structured value is left out. */
    private static Map<String, String> propertiesOf(Map<String, Object> properties) {
        Map<String, String> read = new LinkedHashMap<>();
        if (properties != null) {
            properties.forEach((key, value) -> {
                if (key != null && (value instanceof String || value instanceof Number || value instanceof Boolean)) {
                    read.put(key, String.valueOf(value));
                }
            });
        }
        return read;
    }

    private <D, T> Optional<T> read(byte[] content, Class<D> type, String what, Function<D, T> mapping) {
        if (content == null) {
            return Optional.empty();
        }
        try {
            D dto = json.readValue(content, type);
            return dto == null ? Optional.empty() : Optional.of(mapping.apply(dto));
        } catch (RuntimeException e) {
            log.warn("A stored {} of the deployment log could not be read: {} It is left out of the site.", what,
                    e.getMessage());
            return Optional.empty();
        }
    }

    private static DeploymentLogVersionFlows.Version versionOf(ContentDtos.VersionDto version) {
        return new DeploymentLogVersionFlows.Version(version.name(), instantOf(version.latestDeploymentAt()),
                durationOf(version.latency()),
                listOf(version.jiraIssues()).stream()
                        .filter(issue -> hasText(issue.key()))
                        .map(issue -> new DeploymentLogJiraIssueLink(issue.key(), issue.url()))
                        .toList(),
                listOf(version.deployments()).stream()
                        .filter(deployment -> hasText(deployment.externalId()))
                        .map(deployment -> new DeploymentLogVersionFlows.Deployment(deployment.externalId(),
                                deployment.environment(), instantOf(deployment.startedAt()), deployment.state(),
                                deployment.stagingType(),
                                listOf(deployment.finalDeploymentEnvironments()).stream()
                                        .filter(Objects::nonNull).toList()))
                        .toList());
    }

    private static DeploymentLogDrift driftOf(String drift) {
        if (drift == null) {
            return null;
        }
        try {
            return DeploymentLogDrift.valueOf(drift);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Instant instantOf(String value) {
        if (!hasText(value)) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static Duration durationOf(String value) {
        if (!hasText(value)) {
            return null;
        }
        try {
            return Duration.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static <T> List<T> listOf(List<T> values) {
        return values == null ? List.of() : values;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
