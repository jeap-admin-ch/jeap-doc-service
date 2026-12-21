package ch.admin.bit.jeap.doc.web.uiapi.architecture;

import ch.admin.bit.jeap.doc.domain.architecture.ComponentSightings;
import ch.admin.bit.jeap.doc.domain.architecture.ComponentSightings.Sighting;
import ch.admin.bit.jeap.doc.domain.architecture.ComponentSightings.SystemSightings;
import ch.admin.bit.jeap.doc.web.uiapi.UiApiPaths;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * How the sightings of a system's components are answered. When a component counts as stale is
 * {@code ComponentSightingsTest}'s business.
 */
class ComponentSightingsControllerTest {

    private final ComponentSightings sightings = mock(ComponentSightings.class);
    private final MockMvcTester mvc =
            MockMvcTester.of(new ComponentSightingsController(sightings, JsonMapper.builder().build()));

    @Test
    void get_thenEveryComponentWithTheTimeAsAPagePrintsIt() {
        when(sightings.ofSystem("prod", "Orders & Co")).thenReturn(Optional.of(new SystemSightings("Orders & Co",
                "prod", List.of(
                new Sighting("orders-service", Instant.parse("2026-12-21T05:05:08Z"), "2026-12-21 06:05:08", false),
                new Sighting("orders-batch", null, null, false)))));

        assertThat(mvc.get().uri(UiApiPaths.COMPONENT_SIGHTINGS)
                .param("environment", "prod").param("system", "Orders & Co"))
                .hasStatusOk()
                .hasContentType(MediaType.APPLICATION_JSON)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-cache")
                .bodyJson().isEqualTo("""
                        {"system": "Orders & Co", "environment": "prod", "components": [
                          {"name": "orders-service", "lastSeenAt": "2026-12-21T05:05:08Z",
                           "lastSeen": "2026-12-21 06:05:08", "stale": false},
                          {"name": "orders-batch", "lastSeenAt": null, "lastSeen": null, "stale": false}]}
                        """, JsonCompareMode.STRICT);
    }

    @Test
    void get_whenTheSystemIsUnknown_thenNoContentRatherThanAnError() {
        when(sightings.ofSystem("prod", "unknown")).thenReturn(Optional.empty());

        assertThat(mvc.get().uri(UiApiPaths.COMPONENT_SIGHTINGS)
                .param("environment", "prod").param("system", "unknown"))
                .hasStatus(204)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-cache")
                .body().isEmpty();
    }

    @Test
    void get_whenNothingIsNamed_thenNoContent() {
        assertThat(mvc.get().uri(UiApiPaths.COMPONENT_SIGHTINGS)).hasStatus(204);
    }
}
