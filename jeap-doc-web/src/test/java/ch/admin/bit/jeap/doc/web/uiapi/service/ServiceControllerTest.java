package ch.admin.bit.jeap.doc.web.uiapi.service;

import ch.admin.bit.jeap.doc.domain.DocumentationProvenance;
import ch.admin.bit.jeap.doc.web.uiapi.UiApiPaths;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** What the footer of every page reads. That it is open is {@code SecurityChainIT}'s business. */
class ServiceControllerTest {

    private final DocumentationProvenance provenance = mock(DocumentationProvenance.class);
    private final MockMvcTester mvc = MockMvcTester.of(new ServiceController(provenance, JsonMapper.builder().build()));

    /** Kept a while by the browser: the version does not change while the instance runs, and every page asks. */
    @Test
    void get_thenTheRunningVersionKeptForFiveMinutes() {
        when(provenance.serviceVersion()).thenReturn(Optional.of("8.3.0"));

        MvcTestResult result = mvc.get().uri(UiApiPaths.SERVICE).exchange();

        assertThat(result).hasStatusOk().hasContentType(MediaType.APPLICATION_JSON)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "max-age=300");
        assertThat(result.getResponse().getHeader(HttpHeaders.ETAG)).startsWith("W/\"sha256:");
        assertThat(result).bodyJson().isStrictlyEqualTo("{\"version\":\"8.3.0\"}");
    }

    @Test
    void get_withTheTagOfTheLastAnswer_thenNotModified() {
        when(provenance.serviceVersion()).thenReturn(Optional.of("8.3.0"));
        String etag = mvc.get().uri(UiApiPaths.SERVICE).exchange().getResponse().getHeader(HttpHeaders.ETAG);

        assertThat(mvc.get().uri(UiApiPaths.SERVICE).header(HttpHeaders.IF_NONE_MATCH, etag))
                .hasStatus(304).body().isEmpty();
    }

    /** A version that cannot be read is said as none, and the footer then names the service without it. */
    @Test
    void get_whenTheVersionCannotBeRead_thenNull() {
        when(provenance.serviceVersion()).thenReturn(Optional.empty());

        assertThat(mvc.get().uri(UiApiPaths.SERVICE)).hasStatusOk().bodyJson()
                .isStrictlyEqualTo("{\"version\":null}");
    }
}
