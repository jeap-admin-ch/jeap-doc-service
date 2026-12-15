package ch.admin.bit.jeap.doc.web.site;

import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.PublishedDocumentation;
import ch.admin.bit.jeap.doc.domain.PublishedMicrosites;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.port.CustomDocumentationStorage;
import ch.admin.bit.jeap.doc.domain.port.StoredObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Which file of which published site a request is answered with, and what is answered when there is none.
 * <p>
 * The published site is a map of files here; that the files come out of the object storage through the real
 * chain is {@code SiteApiIT}'s business, and how one file is written {@link SiteContentResponseTest}'s.
 * <p>
 * The guard on the path a request becomes an object key from is asserted as a unit too. The container normalises
 * and would already refuse what could leave the application root. This is checked here as well because the key is
 * built by concatenation, over a bucket that also holds the uploaded bundles - and a rule that matters should not
 * live only in another component. Through MockMvc the escapes are re-encoded and the two halves of the guard
 * cannot be told apart.
 */
class SiteRequestHandlerTest {

    private static final String SITE = "default";
    private static final String MICROSITE = "/microsites/orders/arc42/5-building-block-view/configuration";

    private final PublishedDocumentation documentation = mock(PublishedDocumentation.class);
    private final PublishedMicrosites microsites = mock(PublishedMicrosites.class);
    private final CustomDocumentationStorage micrositeStorage = mock(CustomDocumentationStorage.class);

    /** The files of the default site's publication, by path within the site. */
    private final Map<String, String> published = new HashMap<>();

    private final SiteRequestHandler handler = new SiteRequestHandler(
            new SitePathResolver(new DocumentationSites(properties(SITE, "governance"))), documentation,
            microsites, micrositeStorage, new MicrositeResponse(new MicrositeShim()));

    @BeforeEach
    void publishTheDefaultSite() {
        published.put("index.html", "<html><body>Documentation</body></html>");
        published.put("404.html", "<html><body>Not found here</body></html>");
        published.put("dev/index.html", "<html><body>Development</body></html>");
        published.put("assets/files/spec.abc123.pdf", "%PDF-1.4");
        when(documentation.isPublished(SITE)).thenReturn(true);
        when(documentation.open(eq(SITE), anyString())).thenAnswer(call ->
                Optional.ofNullable(published.get(call.<String>getArgument(1))).map(SiteRequestHandlerTest::stored));
        when(documentation.exists(eq(SITE), anyString()))
                .thenAnswer(call -> published.containsKey(call.<String>getArgument(1)));
        when(microsites.prefixOf(any())).thenReturn(Optional.empty());
    }

    @Test
    void handle_whenAPageIsPublished_thenItIsServed() throws IOException {
        MockHttpServletResponse response = handle("GET", "/dev/", null);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("Development");
    }

    /** The site is addressed by the path within the application, whatever the service is deployed under. */
    @Test
    void handle_whenTheServiceRunsUnderAContextPath_thenThePathWithinItIsServed() throws IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/docs/dev/");
        request.setContextPath("/docs");

        MockHttpServletResponse response = handle(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("Development");
    }

    /**
     * Only GET and HEAD reach the documentation. A misdirected write would otherwise be told the documentation is
     * missing rather than what is wrong with it.
     */
    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    void handle_whenNotARead_thenMethodNotAllowedWithoutLookingAnythingUp(String method) throws IOException {
        assertThat(handle(method, "/dev/", null).getStatus()).isEqualTo(405);
        verifyNoInteractions(documentation, microsites, micrositeStorage);
    }

    @Test
    void handle_whenThePathCouldLeaveTheSite_thenNotFoundWithoutLookingAnythingUp() throws IOException {
        assertThat(handle("GET", "/dev/%2e%2e/index.html", null).getStatus()).isEqualTo(404);
        verifyNoInteractions(documentation, microsites, micrositeStorage);
    }

    /**
     * A path with no extension is a route, generated with a trailing slash; the query goes with the redirect,
     * because /search?q=upload is a link readers share and a 301 is cached for ever.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/dev | ''         | /dev/",
            "/dev | q=upload   | /dev/?q=upload"})
    void handle_whenARouteLacksItsTrailingSlash_thenRedirectedToTheCanonicalForm(String path, String query,
                                                                                  String location)
            throws IOException {
        MockHttpServletResponse response = handle("GET", path, query.isEmpty() ? null : query);

        assertThat(response.getStatus()).isEqualTo(301);
        assertThat(response.getHeader(HttpHeaders.LOCATION)).isEqualTo(location);
    }

    /**
     * Docusaurus writes a link to a file a page links to - a PDF, a JSON file - with the trailing slash of a
     * route, and without the redirect the reader following it gets the not-found page.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "''         | /assets/files/spec.abc123.pdf",
            "download=1 | /assets/files/spec.abc123.pdf?download=1"})
    void handle_whenAFileIsAddressedWithATrailingSlash_thenRedirectedToTheFile(String query, String location)
            throws IOException {
        MockHttpServletResponse response = handle("GET", "/assets/files/spec.abc123.pdf/",
                query.isEmpty() ? null : query);

        assertThat(response.getStatus()).isEqualTo(301);
        assertThat(response.getHeader(HttpHeaders.LOCATION)).isEqualTo(location);
    }

    /**
     * The canonical form is checked before the reader is sent to it, since a 301 is cached for ever: a typo that
     * redirected would keep redirecting long after the site had changed. And an index written out is a request
     * for that index, not for the file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"/a-route-nobody-generated", "/assets/files/nothing.abc123.pdf/",
            "/assets/files/spec.abc123.pdf/index.html", "/a-page-that-was-never-generated.html"})
    void handle_whenNothingIsPublishedThere_thenTheSitesOwnNotFoundPageRatherThanARedirect(String path)
            throws IOException {
        MockHttpServletResponse response = handle("GET", path, null);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader(HttpHeaders.LOCATION)).isNull();
        assertThat(response.getContentAsString()).contains("Not found here");
    }

    /** A site published before it had a not-found page answers with an empty one rather than an error. */
    @Test
    void handle_whenTheSiteHasNoNotFoundPage_thenAnEmptyNotFound() throws IOException {
        published.remove("404.html");

        MockHttpServletResponse response = handle("GET", "/a-page-that-was-never-generated.html", null);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).isEmpty();
    }

    /**
     * A site that is not generated yet is not a wrong URL, and neither is one whose front page the bucket's
     * lifecycle rule expired while the row still records it as published: the answer says the documentation is on
     * its way. That includes an address that once was something else - the live status used to sit beside the
     * site - which is content again, answered like any other path of the site.
     */
    @ParameterizedTest
    @ValueSource(strings = {"/site/governance/", "/site/governance/live-status.json"})
    void handle_whenTheSiteIsNotPublished_thenServiceUnavailable(String path) throws IOException {
        MockHttpServletResponse response = handle("GET", path, null);

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("30");
        assertThat(response.getContentType()).startsWith("text/html");
    }

    @Test
    void handle_whenThePublishedSitesFrontPageIsGone_thenServiceUnavailableRatherThanNotFound() throws IOException {
        published.remove("index.html");

        assertThat(handle("GET", "/", null).getStatus()).isEqualTo(503);
        assertThat(handle("GET", "/a-page-that-was-never-generated.html", null).getStatus())
                .describedAs("only the site as a whole being absent says something different")
                .isEqualTo(404);
    }

    /**
     * A microsite is read inside a frame, where the site's own not-found page would draw a second navbar. A set
     * that is not published and a file it does not hold both name documentation that is not there.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void handle_whenTheMicrositeHoldsNoSuchFile_thenTheServicesOwnPage(boolean setPublished) throws IOException {
        if (setPublished) {
            when(microsites.prefixOf(any())).thenReturn(Optional.of("custom/orders/1"));
            when(micrositeStorage.openFile("custom/orders/1", "guide/missing.html")).thenReturn(Optional.empty());
        }

        MockHttpServletResponse response = handle("GET", MICROSITE + "/guide/missing.html", null);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-cache");
        assertThat(response.getContentAsString()).contains("has no such file", "../index.html");
        verifyNoInteractions(documentation);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/../uploads/docs/1/1/bundle.zip",
            "/dev/../../index.html",
            "/..",
            "/dev/..",
            "/dev\\\\..\\\\index.html",
            "/dev/%2e%2e/index.html",
            "/index.html%00.png"})
    void isSuspicious_whenThePathCouldLeaveTheSite_thenItIsRefused(String path) {
        assertThat(SiteRequestHandler.isSuspicious(path)).isTrue();
    }

    /**
     * And the other half: a documentation site is full of dots, and none of these may be refused.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "/",
            "/index.html",
            "/dev/index.html",
            "/assets/js/main.abc123.js",
            "/assets/js/runtime~main.1a2b3c.js",
            "/robots.txt",
            "/systems/orders/api/index.html",
            "/img/logo.svg",
            "/1-intro/index.html",
            "/uebersicht/index.html"})
    void isSuspicious_whenThePathIsAnOrdinaryPageOrAsset_thenItIsServed(String path) {
        assertThat(SiteRequestHandler.isSuspicious(path)).isFalse();
    }

    /**
     * A file whose name merely contains two dots in a row is not a traversal - but it is also not something a
     * site generator emits, so the guard is deliberately blunt and this records that choice.
     */
    @Test
    void isSuspicious_whenTwoDotsAreInsideAName_thenItIsRefusedToo() {
        assertThat(SiteRequestHandler.isSuspicious("/release..notes.html")).isTrue();
    }

    private MockHttpServletResponse handle(String method, String path, String query) throws IOException {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setQueryString(query);
        return handle(request);
    }

    private MockHttpServletResponse handle(MockHttpServletRequest request) throws IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.handleRequest(request, response);
        return response;
    }

    private static StoredObject stored(String body) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return new StoredObject(new ByteArrayInputStream(bytes), bytes.length, "\"" + body.hashCode() + "\"",
                "text/html;charset=UTF-8");
    }

    private static SiteProperties properties(String... ids) {
        SiteProperties properties = new SiteProperties();
        Map<String, SiteProperties.Site> sites = new LinkedHashMap<>();
        for (String id : ids) {
            sites.put(id, new SiteProperties.Site());
        }
        properties.setSites(sites);
        return properties;
    }
}
