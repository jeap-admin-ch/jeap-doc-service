package ch.admin.bit.jeap.doc.web.uiapi.sites;

import ch.admin.bit.jeap.doc.domain.DocumentationLiveStatus;
import ch.admin.bit.jeap.doc.domain.DocumentationProvenance;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ImportOutcome;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * How the live status of a site is answered. What it holds, and that it discloses nothing a reader of the site may
 * not see, is {@code DocumentationProvenanceTest}'s business; that a page fetches it without a token is
 * {@code SiteServingBrowserIT}'s and {@code SecurityChainIT}'s.
 */
class SiteLiveStatusControllerTest {

    private static final Instant AT = Instant.parse("2026-11-20T12:00:00Z");
    private static final Instant LAST_READ = Instant.parse("2026-11-20T11:45:00Z");

    private final DocumentationProvenance provenance = mock(DocumentationProvenance.class);
    private final MockMvcTester mvc = MockMvcTester.of(new SiteLiveStatusController(provenance));

    @Test
    void get_thenTheStatusOfTheSiteAndNeverCached() {
        when(provenance.liveStatusOf("orders")).thenReturn(Optional.of(new DocumentationLiveStatus("orders", AT,
                List.of(new DocumentationLiveStatus.EnvironmentStatus("prod", true, LAST_READ, ImportOutcome.FAILED,
                                false, "20 Nov 2026, 12:45; the last run did not read it"),
                        new DocumentationLiveStatus.EnvironmentStatus("dev", false, null, null, false, "")),
                List.of(new DocumentationLiveStatus.ScheduleStatus("0 0 4 * * *", AT.plusSeconds(57_600),
                        "in 16 hours")))));

        assertThat(mvc.get().uri(DocumentationLiveStatus.pathOf("orders")))
                .hasStatusOk()
                .hasContentType(MediaType.APPLICATION_JSON)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-store")
                .bodyJson().isEqualTo("""
                        {"site": "orders", "at": "2026-11-20T12:00:00Z",
                         "environments": [
                           {"id": "prod", "modelConfigured": true, "lastReadAt": "2026-11-20T11:45:00Z",
                            "lastOutcome": "FAILED", "behind": false,
                            "lastRead": "20 Nov 2026, 12:45; the last run did not read it"},
                           {"id": "dev", "modelConfigured": false, "lastReadAt": null, "lastOutcome": null,
                            "behind": false, "lastRead": ""}],
                         "schedules": [{"cron": "0 0 4 * * *", "nextAt": "2026-11-21T04:00:00Z",
                                        "next": "in 16 hours"}]}
                        """, JsonCompareMode.STRICT);
    }

    @Test
    void get_whenTheSiteIsNotConfigured_thenNotFoundAsAProblemDocument() {
        when(provenance.liveStatusOf("no-such-site")).thenReturn(Optional.empty());

        assertThat(mvc.get().uri(DocumentationLiveStatus.pathOf("no-such-site")))
                .hasStatus(404)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().extractingPath("$.status").isEqualTo(404);
    }
}
