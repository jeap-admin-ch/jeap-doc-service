package ch.admin.bit.jeap.doc.deploymentlog;

import java.util.List;
import java.util.Map;

/**
 * The parts of the stored {@code /docs-api} payloads the deployment pages are written from. Times and durations
 * are read as text and parsed where they are used, so that one malformed value does not make a whole body
 * unreadable.
 */
final class ContentDtos {

    private ContentDtos() {
    }

    record EnvironmentsDto(List<EnvironmentDto> environments, String versionFlowStart, String versionFlowEnd) {
    }

    record EnvironmentDto(String name, Integer stagingOrder, Boolean development, Boolean productive) {
    }

    record SystemsDto(List<SystemDto> systems) {
    }

    record SystemDto(String name, String group, List<String> aliases, List<ComponentDto> components) {
    }

    record ComponentDto(String name, Boolean active) {
    }

    record CurrentStateDto(String system, List<CurrentComponentDto> components) {
    }

    record CurrentComponentDto(String name, Boolean active, List<CellDto> environments) {
    }

    record CellDto(String environment, String version, String deployedAt, String externalId, String drift) {
    }

    record VersionFlowsDto(String system, List<FlowComponentDto> components) {
    }

    record FlowComponentDto(String name, List<VersionDto> versions) {
    }

    record VersionDto(String name, String latestDeploymentAt, String latency, List<JiraIssueDto> jiraIssues,
                      List<FlowDeploymentDto> deployments) {
    }

    record FlowDeploymentDto(String externalId, String environment, String startedAt, String state,
                             String stagingType, List<String> finalDeploymentEnvironments) {
    }

    record JiraIssueDto(String key, String url) {
    }

    record JiraProjectsDto(List<JiraProjectDto> projects) {
    }

    record JiraProjectDto(String key) {
    }

    record JiraIssuesDto(String project, List<IssueDto> issues) {
    }

    record IssueDto(String key, String url, IssueStatusDto status, LatestDeploymentDto latestDeployment,
                    List<String> deployments) {
    }

    record IssueStatusDto(String reached, String failedHigher) {
    }

    record LatestDeploymentDto(String externalId, String startedAt) {
    }

    record DeploymentDto(String externalId, String kind, String state, String startedAt, String endedAt,
                         String startedBy, String system, String component, String environment,
                         List<String> deploymentTypes, VersionNameDto version, ChangelogDto changelog) {
    }

    record VersionNameDto(String name) {
    }

    record ChangelogDto(List<JiraIssueDto> jiraIssues) {
    }

    /**
     * What the details page shows of a deployment: the fields of the deployment pages the Deployment Log Service
     * wrote to Confluence, and no other. A property's value is read as any JSON value, so that one that is not
     * text leaves only itself out.
     */
    record DeploymentDetailsDto(String externalId, String kind, String state, String message, String startedAt,
                                String endedAt, String startedBy, String system, String component,
                                String environment, String sequence, List<String> deploymentTypes,
                                DetailsVersionDto version, TargetDto target, RemedyChangeDto remedyChange,
                                List<LinkDto> links, List<LinkDto> buildJobLinks, Map<String, Object> properties,
                                DetailsChangelogDto changelog) {
    }

    record DetailsVersionDto(String name, String versionControlUrl, DeploymentUnitDto deploymentUnit) {
    }

    record DeploymentUnitDto(String type, String coordinates, String artifactRepositoryUrl) {
    }

    record TargetDto(String type, String url, String details) {
    }

    record RemedyChangeDto(String id, String url) {
    }

    record LinkDto(String label, String url) {
    }

    record DetailsChangelogDto(String comment, String comparedToVersion, List<JiraIssueDto> jiraIssues) {
    }
}
