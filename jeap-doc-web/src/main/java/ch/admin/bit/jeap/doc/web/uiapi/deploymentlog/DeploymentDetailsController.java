package ch.admin.bit.jeap.doc.web.uiapi.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDetails;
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
 * One deployment, which the details page of a deployment reads in the reader's browser.
 * <p>
 * Open, like the sites it is shown on, and answered from what the deployment-log import stored - see
 * {@link DeploymentLogDetails}. The deployment is handed on as the Deployment Log Service delivered it, so a field
 * it adds reaches the page without a change here.
 */
@RestController
@Tag(name = "ui-api", description = "What the pages of the documentation sites read in the browser - open, read-only")
@RequiredArgsConstructor
class DeploymentDetailsController {

    private final DeploymentLogDetails details;
    private final JsonMapper json;

    /**
     * A query parameter rather than a path segment, as everywhere else in the API: an identifier may hold
     * characters a path segment cannot carry past the firewall.
     * <p>
     * {@code links} is empty in this version: a link is set only where its target exists, and no page a link would
     * lead to is written yet.
     */
    @Operation(summary = "One deployment of the Deployment Log Service",
            description = "The deployment as the Deployment Log Service's docs API delivers it, and the links of "
                          + "the documentation pages it relates to. Answered from the deployments this service "
                          + "imported, never from the Deployment Log Service. 404 as a problem document where no "
                          + "site shows the deployment log, or no deployment of the identifier is imported. A weak "
                          + "entity tag, no-cache, and 304 for a matching If-None-Match.")
    @GetMapping(UiApiPaths.DEPLOYMENT_DETAILS)
    public ResponseEntity<byte[]> deployment(@RequestParam(required = false) String externalId,
                                             HttpServletRequest request) {
        return details.of(externalId)
                .map(deployment -> EntityTagged.json(body(deployment)))
                .orElseGet(() -> notFound(request));
    }

    private byte[] body(DeploymentLogDeployment deployment) {
        ObjectNode body = json.createObjectNode();
        body.set("deployment", json.readTree(deployment.content()));
        body.putObject("links");
        return json.writeValueAsBytes(body);
    }

    /**
     * An RFC 9457 problem document, written here rather than by an exception handler: the answer is bytes either
     * way, and nothing else below {@code /ui-api} answers one. Never stored: the import may store the deployment a
     * moment later, and the page has to see it then.
     */
    private ResponseEntity<byte[]> notFound(HttpServletRequest request) {
        ObjectNode problem = json.createObjectNode()
                .put("type", "about:blank")
                .put("title", HttpStatus.NOT_FOUND.getReasonPhrase())
                .put("status", HttpStatus.NOT_FOUND.value())
                .put("detail", "No deployment of this identifier is shown.")
                .put("instance", request.getRequestURI());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(json.writeValueAsBytes(problem));
    }
}
