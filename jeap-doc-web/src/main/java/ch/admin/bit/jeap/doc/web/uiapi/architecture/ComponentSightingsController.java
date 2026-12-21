package ch.admin.bit.jeap.doc.web.uiapi.architecture;

import ch.admin.bit.jeap.doc.domain.architecture.ComponentSightings;
import ch.admin.bit.jeap.doc.web.uiapi.EntityTagged;
import ch.admin.bit.jeap.doc.web.uiapi.UiApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * When the components of a system were last seen, which a component page reads in the reader's browser rather
 * than carrying it - see {@link ComponentSightings}.
 * <p>
 * Open, like the pages it is shown on: the pages printed the same values before. One resource per system, so
 * that the component pages of a system share one entity tag.
 */
@RestController
@Tag(name = "ui-api", description = "What the pages of the documentation sites read in the browser - open, read-only")
@RequiredArgsConstructor
class ComponentSightingsController {

    private final ComponentSightings sightings;
    private final JsonMapper json;

    /**
     * <b>{@code 204} where there is nothing to show</b>, like the excerpts: every component page asks, and a
     * browser reports every {@code 404} of a fetch as a resource that failed to load.
     */
    @Operation(summary = "When the components of a system were last seen",
            description = "Per component of the system in the environment: when an importer of the architecture "
                          + "repository last saw it, and whether that is longer ago than the stale limit. "
                          + "Answered from the imported model. 204 without a body for an unknown system or "
                          + "environment. A weak entity tag, no-cache, and 304 for a matching If-None-Match.")
    @GetMapping(UiApiPaths.COMPONENT_SIGHTINGS)
    public ResponseEntity<byte[]> componentSightings(@RequestParam(required = false) String environment,
                                                     @RequestParam(required = false) String system) {
        return sightings.ofSystem(environment, system)
                .map(found -> EntityTagged.json(json.writeValueAsBytes(ComponentSightingsDto.of(found))))
                .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noCache()).build());
    }
}
