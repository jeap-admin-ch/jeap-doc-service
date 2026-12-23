package ch.admin.bit.jeap.doc.web.uiapi.service;

import ch.admin.bit.jeap.doc.domain.DocumentationProvenance;
import ch.admin.bit.jeap.doc.web.uiapi.EntityTagged;
import ch.admin.bit.jeap.doc.web.uiapi.UiApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;

/**
 * The version of the doc service that is running, which the footer of every page reads in the reader's browser.
 * <p>
 * Read rather than written into the pages: a page carrying it would change with every release, and every part of
 * every site would be generated again for a release that changed nothing in them.
 */
@RestController
@Tag(name = "ui-api", description = "What the pages of the documentation sites read in the browser - open, read-only")
@RequiredArgsConstructor
class ServiceController {

    /**
     * How long a browser keeps the answer without asking again. It does not change while an instance runs, and
     * every page asks: a deployment shows in the footers within this time.
     */
    static final Duration KEPT_FOR = Duration.ofMinutes(5);

    private final DocumentationProvenance provenance;
    private final JsonMapper json;

    @Operation(summary = "The doc service that is running",
            description = "The version of the doc service that answers, which the footer of every page names. Null "
                          + "where it cannot be read. Kept by the browser for five minutes, with a weak entity tag "
                          + "and 304 for a matching If-None-Match.")
    @GetMapping(UiApiPaths.SERVICE)
    public ResponseEntity<byte[]> service() {
        return EntityTagged.json(json.writeValueAsBytes(new ServiceDto(provenance.serviceVersion().orElse(null))),
                CacheControl.maxAge(KEPT_FOR));
    }
}
