package ch.admin.bit.jeap.doc.deploymentlog;

import java.util.List;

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
}
