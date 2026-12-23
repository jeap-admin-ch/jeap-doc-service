package ch.admin.bit.jeap.doc.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which of the service's security filter chains answers a request, and what it lets through without a token.
 * <p>
 * Three chains of the service and the ones of the jEAP starters decide by path and order: {@code /api} needs a
 * bearer token, {@code /ui-api} is open for reading and closed for writing, and everything else is the open
 * documentation. Only the real filter chain has all of them in their real order, so this is a test on the
 * shared context; who may call an endpoint once authenticated is the web slices' business.
 * <p>
 * The paths are written out rather than taken from the paths classes: what is pinned is the URL a caller uses.
 */
class SecurityChainIT extends DocServiceIntegrationTestBase {

    @Autowired
    private MockMvcTester mvc;

    /**
     * Every endpoint below {@code /api}, and a path nothing answers on: the chain decides by the path, so an
     * endpoint added later is closed before any controller sees the request.
     */
    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "PUT,    /api/uploads/docs/8f1c9a2e-6a1a-4a5f-9a5e-2b0f9a3c1d77?system=orders",
            "GET,    /api/uploads/docs/8f1c9a2e-6a1a-4a5f-9a5e-2b0f9a3c1d77?system=orders",
            "POST,   /api/uploads/docs/validation?system=orders",
            "DELETE, /api/docs/custom/sets?system=orders&location=5-building-block-view&topic=api",
            "DELETE, /api/docs/custom/subjects?system=orders",
            "DELETE, /api/docs/custom/systems?system=orders",
            "DELETE, /api/docs/custom/sites?site=governance",
            "GET,    /api/sites",
            "GET,    /api/sites/governance",
            "GET,    /api/sites/governance/builds",
            "POST,   /api/sites/governance/builds",
            "GET,    /api/sites/governance/builds/1",
            "GET,    /api/sites/governance/parts",
            "DELETE, /api/sites/governance/parts/system-gone",
            "GET,    /api/sites/governance/parts/shell/builds",
            "POST,   /api/sites/governance/parts/shell/builds",
            "GET,    /api/architecture/environments",
            "POST,   /api/architecture/imports",
            "POST,   /api/architecture/environments/dev/imports",
            "POST,   /api/deployment-log/webhook",
            "GET,    /api/deployment-log/imports",
            "POST,   /api/deployment-log/imports",
            "POST,   /api/governance/webhook",
            "GET,    /api/an-endpoint-nobody-maps",
    })
    void api_withoutAToken_thenUnauthorizedAndAskedForABearerToken(HttpMethod method, String path) {
        MvcTestResult result = mvc.method(method).uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
    }

    /**
     * What the pages read in the browser needs no token, and nothing below {@code /ui-api} may be written to.
     * Each read is answered as the endpoint answers for this context, where no site shows governance or
     * deployment-log data and no landscape is imported.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "/ui-api/sites/default/live-status,                               200",
            "/ui-api/service,                                                 200",
            "/ui-api/excerpts/governance/systems?system=orders,               204",
            "/ui-api/excerpts/deployments?component=orders-api,               204",
            "/ui-api/deployment-log/deployments?externalId=orders-api-PROD-1, 404",
            "/ui-api/deployment-log/stages?environment=PROD,                  204",
            "/ui-api/architecture/component-sightings?environment=dev&system=orders, 204"})
    void uiApi_isOpenForReadsAndClosedForWrites(String path, int readStatus) {
        for (HttpMethod read : new HttpMethod[]{HttpMethod.GET, HttpMethod.HEAD}) {
            assertThat(mvc.method(read).uri(path).exchange())
                    .describedAs("%s %s", read, path)
                    .hasStatus(readStatus);
        }
        for (HttpMethod write : new HttpMethod[]{HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH,
                HttpMethod.DELETE}) {
            assertThat(mvc.method(write).uri(path).exchange())
                    .describedAs("%s %s", write, path)
                    .hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    /**
     * The documentation is open, and the API chain is matched by path rather than by a substring: a page may
     * live at {@code .../api/}, and a first segment may merely look like somebody's API. Whether the page exists
     * depends on what this context has published; that the chain lets the request through is the point.
     */
    @ParameterizedTest
    @ValueSource(strings = {"/", "/guide/api/", "/systems/orders/api/", "/orders-api/index.html",
            "/api-gateway/index.html", "/site/governance/"})
    void documentation_withoutAToken_thenNotRefused(String path) {
        MvcTestResult result = mvc.get().uri(path).exchange();

        assertThat(result.getResponse().getStatus())
                .describedAs("GET %s", path)
                .isNotIn(HttpStatus.UNAUTHORIZED.value(), HttpStatus.FORBIDDEN.value());
        assertThat(result).headers().doesNotContainHeader(HttpHeaders.WWW_AUTHENTICATE);
    }

    /**
     * The documentation is the last handler, after Spring's resource handlers: a catch-all matched ahead of them
     * would answer for the Swagger UI's assets with the site's not-found page, and the UI would not load.
     */
    @Test
    void swaggerUiAsset_thenTheResourceHandlerServesItRatherThanTheSite() {
        assertThat(mvc.get().uri("/swagger-ui/swagger-ui.css"))
                .hasStatusOk()
                .hasContentTypeCompatibleWith("text/css");
    }
}
