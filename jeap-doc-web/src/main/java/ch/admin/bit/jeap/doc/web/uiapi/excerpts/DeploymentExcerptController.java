package ch.admin.bit.jeap.doc.web.uiapi.excerpts;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentExcerpts;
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

import java.util.List;

/**
 * The deployment excerpt a system's and a component's architecture page show, read in the reader's browser.
 * <p>
 * Open, like the sites it is shown on, and answered from what the deployment-log import stored - see
 * {@link DeploymentExcerpts}. A system page asks for all of its components at once: one request per page view.
 */
@RestController
@Tag(name = "ui-api", description = "What the pages of the documentation sites read in the browser - open, read-only")
@RequiredArgsConstructor
class DeploymentExcerptController {

    private final DeploymentExcerpts excerpts;
    private final JsonMapper json;

    /**
     * <b>{@code 204} where there is nothing to show</b> rather than a {@code 404}, as for the governance excerpt:
     * every generated system and component page asks, on every instance - one without a deployment site among
     * them - and a browser reports every {@code 404} of a fetch as a resource that failed to load. A request no
     * page sends, without a component or with too many, is a {@code 400}.
     */
    @Operation(summary = "The deployment excerpt of components",
            description = "Per component its system, the version on each environment with the deployment that put it "
                          + "there, and its five latest deployments in every state, with links into the deployment "
                          + "site. Name each component in a parameter of its own, at most "
                          + DeploymentExcerpts.MAX_COMPONENTS + ". Answered from the deployments this service "
                          + "imported, never from the Deployment Log Service. 204 without a body where no site shows "
                          + "the deployment log, nothing is imported yet, or none of the components is known; 400 "
                          + "without a component or with too many. A weak entity tag, no-cache, and 304 for a "
                          + "matching If-None-Match.")
    @GetMapping(UiApiPaths.DEPLOYMENT_EXCERPT)
    public ResponseEntity<byte[]> deploymentExcerpt(
            @RequestParam(name = "component", required = false) List<String> components,
            HttpServletRequest request) {
        if (components == null || components.isEmpty()) {
            return badRequest(request, "Name at least one component.");
        }
        if (components.size() > DeploymentExcerpts.MAX_COMPONENTS) {
            return badRequest(request, "Name at most %d components.".formatted(DeploymentExcerpts.MAX_COMPONENTS));
        }
        return excerpts.ofComponents(components)
                .map(excerpt -> EntityTagged.json(
                        json.writeValueAsBytes(DeploymentExcerptDto.of(excerpt, request.getContextPath()))))
                .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noCache()).build());
    }

    /** An RFC 9457 problem document, written here as the details read API writes its own. */
    private ResponseEntity<byte[]> badRequest(HttpServletRequest request, String detail) {
        ObjectNode problem = json.createObjectNode()
                .put("type", "about:blank")
                .put("title", HttpStatus.BAD_REQUEST.getReasonPhrase())
                .put("status", HttpStatus.BAD_REQUEST.value())
                .put("detail", detail)
                .put("instance", request.getRequestURI());
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(json.writeValueAsBytes(problem));
    }
}
