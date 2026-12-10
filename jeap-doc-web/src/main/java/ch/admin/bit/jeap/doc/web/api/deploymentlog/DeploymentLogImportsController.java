package ch.admin.bit.jeap.doc.web.api.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportPickup;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportStatus;
import ch.admin.bit.jeap.doc.web.api.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Reports what the deployment-log imports have been doing, and asks for a full one.
 */
@Slf4j
@RestController
@Tag(name = "deployment-log", description = "The Deployment Log Service's webhook and the import status")
@RequiredArgsConstructor
class DeploymentLogImportsController {

    private final DeploymentLogImportStatus status;
    private final DeploymentLogImportPickup pickup;

    @Operation(summary = "What the deployment-log imports last did",
            description = "One entry per run - scoped (webhook calls), hourly and full - with when it last ran, "
                          + "when it last succeeded, what it did and why it failed.")
    @GetMapping(path = DeploymentLogApiPaths.IMPORTS, produces = "application/json")
    @PreAuthorize(Roles.HAS_SITES_READ_ROLE)
    public DeploymentLogImportsDto imports() {
        return new DeploymentLogImportsDto(status.isConfigured(),
                status.states().stream().map(DeploymentLogImportsDto.ImportStateDto::of).toList());
    }

    @Operation(summary = "Ask for a full deployment-log import",
            description = "Answers 202 and reconciles every day in the background, on this instance. 404 when no "
                          + "Deployment Log Service is configured, 503 while this instance is stopping.")
    @PostMapping(path = DeploymentLogApiPaths.IMPORTS)
    @PreAuthorize(Roles.HAS_SITES_ADMIN_ROLE)
    public ResponseEntity<Void> requestAFullImport(Authentication caller) {
        if (!status.isConfigured()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No Deployment Log Service is configured, so "
                                                                     + "there is nothing to import. Configure "
                                                                     + "jeap.doc.deploymentlog.url.");
        }
        if (!pickup.whenAskedForAFullImport()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "This instance is stopping.");
        }
        log.info("A full deployment-log import was asked for over the API by {}.",
                caller == null ? "an unnamed caller" : caller.getName());
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }
}
