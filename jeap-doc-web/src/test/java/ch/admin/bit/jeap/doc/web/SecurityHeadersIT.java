package ch.admin.bit.jeap.doc.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The doc service ships its own defaults for the headers of the jEAP web config starter. They only hold if they
 * win over the defaults of the starter itself, which this test pins: the documentation the service serves is
 * self-contained, so the policy must allow no external content - not even the origin of the OAuth2 issuer, which
 * the starter adds to its own default policy. What it does have to allow is what the site generator itself
 * emits: an inline script for the colour mode, and the diagram plugin's engine.
 */
class SecurityHeadersIT extends DocServiceIntegrationTestBase {

    private static final String EXPECTED_CONTENT_SECURITY_POLICY =
            "default-src 'none'; script-src 'self' 'unsafe-inline' 'wasm-unsafe-eval'; " +
            "style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self'; connect-src 'self'; " +
            "worker-src 'self' blob:; frame-src 'self'; frame-ancestors 'none'; base-uri 'none'; " +
            "form-action 'none'";

    @Autowired
    private MockMvcTester mvc;

    /**
     * The whole policy, so it allows a frame of the site's own origin - a page frames an uploaded microsite served
     * from it - and nobody to frame the site. An uploaded SVG is a document on the site's origin, and opening one
     * directly runs its script, so {@code SiteHeaders} sandboxes it on top of the policy; that the starter's
     * filter applies it is what only the real chain shows.
     */
    @Test
    void get_whenPathIsNotTheApi_thenCarriesTheContentSecurityPolicyOfTheDocService() {
        assertThat(mvc.get().uri("/some-documentation-page.html"))
                .hasHeader("Content-Security-Policy", EXPECTED_CONTENT_SECURITY_POLICY);
        assertThat(mvc.get().uri("/systems/orders/12-glossary/diagram.svg"))
                .hasHeader("Content-Security-Policy", EXPECTED_CONTENT_SECURITY_POLICY + "; sandbox");
    }

    /**
     * The jEAP web configuration leaves `/api` prefixes and `-api` suffixes without security headers, matched
     * against the first path segment - and the default site owns the context root, so its environments and
     * everything below them take that segment. The doc service pins both skip lists, so a page whose path
     * merely looks like somebody's API keeps its Content-Security-Policy: a tree served without one is not
     * something to discover later.
     */
    @ParameterizedTest
    @ValueSource(strings = {"/orders-api/index.html", "/api-gateway/index.html"})
    void get_whenThePathLooksLikeAnApiOfSomeSystem_thenTheSecurityHeadersAreStillThere(String path) {
        assertThat(mvc.get().uri(path))
                .hasHeader("Content-Security-Policy", EXPECTED_CONTENT_SECURITY_POLICY)
                .hasHeader("X-Content-Type-Options", "nosniff");
    }
}
