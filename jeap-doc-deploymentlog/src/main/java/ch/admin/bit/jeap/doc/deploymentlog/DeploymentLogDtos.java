package ch.admin.bit.jeap.doc.deploymentlog;

import java.time.LocalDate;
import java.util.List;

/**
 * The parts of the Deployment Log Service's {@code /docs-api} payloads the import reads to decide what to
 * fetch. Everything else is stored as it arrived.
 * <p>
 * The {@code etag} fields of the bodies carry the tag without the quotes of the {@code ETag} header.
 */
final class DeploymentLogDtos {

    private DeploymentLogDtos() {
    }

    record SystemsIndexDto(List<SystemEntryDto> systems) {
    }

    record SystemEntryDto(String name, ResourceLinkDto currentState, ResourceLinkDto versionFlows) {
    }

    record ResourceLinkDto(String etag, String contentUrl) {
    }

    record JiraProjectsIndexDto(List<JiraProjectEntryDto> projects) {
    }

    record JiraProjectEntryDto(String key, Integer issues, String etag, String contentUrl) {
    }

    record DaysIndexDto(List<DayEntryDto> days) {
    }

    record DayEntryDto(LocalDate day, Integer deployments, String etag, String contentUrl) {
    }

    /**
     * The key columns of one deployment. {@code startedAt} is read as text: bound as a date-time, Jackson would
     * move it to UTC, and the day it falls on is the day in the offset it was written with.
     */
    record DeploymentKeysDto(String externalId, String startedAt, String system, String component,
                             String environment, String etag) {
    }
}
