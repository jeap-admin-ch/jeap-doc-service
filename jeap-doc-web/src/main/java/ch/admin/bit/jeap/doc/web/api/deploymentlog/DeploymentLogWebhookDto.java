package ch.admin.bit.jeap.doc.web.api.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogNotification;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * The body of the webhook call, as the Deployment Log Service sends it. Only what names something to read is
 * used; {@code occurredAt} is for the log line.
 */
@Schema(description = "A deployment the Deployment Log Service recorded or changed")
record DeploymentLogWebhookDto(
        @Schema(description = "Identifies the event; a repeated delivery of it is ignored",
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6") String eventId,
        @Schema(description = "deployment-started, undeployment-started or deployment-finished",
                example = "deployment-finished") String type,
        @Schema(description = "When the event happened") OffsetDateTime occurredAt,
        @Schema(description = "The deployment the event is about") DeploymentDto deployment,
        @Schema(description = "The system of the deployment", example = "orders") String system,
        @Schema(description = "The component of the deployment", example = "orders-api") String component,
        @Schema(description = "The environment of the deployment", example = "PROD") String environment,
        @Schema(description = "The Jira issues the deployment's changelog names") List<String> jiraIssueKeys,
        @Schema(description = "Whether the event changed what is deployed") boolean currentStateChanged) {

    @Schema(description = "The deployment an event is about")
    record DeploymentDto(
            @Schema(description = "The deployment's identifier in the Deployment Log Service",
                    example = "orders-api-PROD-41") String externalId,
            @Schema(description = "The deployment's entity tag after the event",
                    example = "\"sha256:9b1f\"") String etag,
            @Schema(description = "The day the deployment started on, as an ISO date",
                    example = "2026-10-20") String day) {
    }

    DeploymentLogNotification toNotification(String eventId) {
        DeploymentDto named = deployment == null ? new DeploymentDto(null, null, null) : deployment;
        return new DeploymentLogNotification(eventId, type, named.externalId(), named.etag(), named.day(), system,
                component, environment, jiraIssueKeys == null ? List.of() : jiraIssueKeys, currentStateChanged);
    }
}
