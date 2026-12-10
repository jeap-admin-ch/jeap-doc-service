package ch.admin.bit.jeap.doc.web.api.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogWebhook;
import ch.admin.bit.jeap.doc.web.api.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.regex.Pattern;

/**
 * Receives the Deployment Log Service's notification that a deployment started or finished.
 * <p>
 * <b>Answers before importing.</b> The import runs on the thread of {@code DeploymentLogImportPickup}; this
 * request never waits for the Deployment Log Service.
 */
@Slf4j
@RestController
@Tag(name = "deployment-log", description = "The Deployment Log Service's webhook and the import status")
@RequiredArgsConstructor
class DeploymentLogWebhookController {

    private static final Pattern LINE_BREAK = Pattern.compile("[\\r\\n]");

    private final DeploymentLogWebhook webhook;

    @Operation(summary = "Report a deployment that started or finished",
            description = "Answers 202 at once and reads what the call names in the background: the deployment, "
                          + "the version flows of its system, its current state when it changed, and the Jira "
                          + "issues of a finished deployment. Calls arriving while an import runs are read "
                          + "together afterwards. A repeated event ID is ignored for a day. A call that names "
                          + "no deployment, day or system leads to a full import instead.")
    @PostMapping(path = DeploymentLogApiPaths.WEBHOOK, consumes = "application/json")
    @PreAuthorize(Roles.HAS_DEPLOYMENT_LOG_NOTIFICATIONS_WRITE_ROLE)
    public ResponseEntity<Void> notifyOfADeployment(@RequestBody DeploymentLogWebhookDto body) {
        String eventId = requireAnEventId(body);
        boolean accepted = webhook.notifyOf(body.toNotification(eventId));
        log.info("The deployment-log webhook reported the event {} ({} of {}): {}.", eventId,
                withoutLineBreaks(body.type()), body.deployment() == null ? null
                        : withoutLineBreaks(body.deployment().externalId()),
                accepted ? "importing" : "already accepted, ignored");
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }

    private static String requireAnEventId(DeploymentLogWebhookDto body) {
        if (body == null || body.eventId() == null || body.eventId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "eventId is required.");
        }
        return withoutLineBreaks(body.eventId());
    }

    private static String withoutLineBreaks(String value) {
        return value == null ? null : LINE_BREAK.matcher(value).replaceAll("_");
    }
}
