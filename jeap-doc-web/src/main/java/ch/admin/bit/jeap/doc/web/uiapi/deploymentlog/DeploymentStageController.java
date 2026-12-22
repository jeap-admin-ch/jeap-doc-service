package ch.admin.bit.jeap.doc.web.uiapi.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogStages;
import ch.admin.bit.jeap.doc.web.uiapi.EntityTagged;
import ch.admin.bit.jeap.doc.web.uiapi.UiApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The recent deployments of one stage, which a stage page of the deployment site reads in the reader's browser.
 * <p>
 * Open, like the sites it is shown on, and answered from what the deployment-log import stored - see
 * {@link DeploymentLogStages}.
 */
@RestController
@Tag(name = "ui-api", description = "What the pages of the documentation sites read in the browser - open, read-only")
@RequiredArgsConstructor
class DeploymentStageController {

    private final DeploymentLogStages stages;
    private final JsonMapper json;

    /**
     * <b>{@code 204} where there is nothing to show</b>, as for the excerpts: a page asks for its own stage, so
     * there is always something to show while a site publishes the deployment log. A request no page sends,
     * without an environment, is a {@code 400}.
     */
    @Operation(summary = "The recent deployments of one stage",
            description = "The newest deployments of all systems on one environment within the overview period of "
                          + "the deployment site, with how many the period has, and the pages of the site each "
                          + "deployment's system and component have, relative to the site's root. Answered from the "
                          + "deployments this service imported, never from the Deployment Log Service. 204 without "
                          + "a body where no site shows the deployment log or the Deployment Log Service lists no "
                          + "environment of the name; 400 without an environment. A weak entity tag, no-cache, and "
                          + "304 for a matching If-None-Match.")
    @GetMapping(UiApiPaths.DEPLOYMENT_STAGE)
    public ResponseEntity<byte[]> stage(@RequestParam(required = false) String environment,
                                        HttpServletRequest request) {
        if (environment == null || environment.isBlank()) {
            return badRequest(request);
        }
        return stages.of(environment)
                .map(stage -> EntityTagged.json(json.writeValueAsBytes(DeploymentStageDto.of(stage))))
                .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noCache()).build());
    }

    /** An RFC 9457 problem document, written here as the details read API writes its own. */
    private ResponseEntity<byte[]> badRequest(HttpServletRequest request) {
        ObjectNode problem = json.createObjectNode()
                .put("type", "about:blank")
                .put("title", HttpStatus.BAD_REQUEST.getReasonPhrase())
                .put("status", HttpStatus.BAD_REQUEST.value())
                .put("detail", "Name the environment.")
                .put("instance", request.getRequestURI());
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(json.writeValueAsBytes(problem));
    }
}
