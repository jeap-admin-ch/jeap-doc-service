package ch.admin.bit.jeap.doc.web.site;

import ch.admin.bit.jeap.doc.domain.BuildTrigger;
import ch.admin.bit.jeap.doc.domain.DocumentationBuild;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.SharedAssets;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import ch.admin.bit.jeap.doc.domain.port.PartPublication;
import ch.admin.bit.jeap.doc.domain.port.SitePublicationStorage;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The documentation as a browser sees it: published into the object storage, served out of it through the open
 * chain, without a token.
 * <p>
 * One happy path, because only the real context has the storage, the handler and its place behind every other
 * handler together. Which file a path is answered with, the redirects, the not-found and not-generated answers
 * and revalidation are {@link SiteRequestHandlerTest}'s, {@link SiteContentResponseTest}'s and
 * {@link EntityTagsTest}'s business; which chain lets the request through is {@code SecurityChainIT}'s.
 */
class SiteApiIT extends DocServiceIntegrationTestBase {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private DocumentationBuildRepository builds;

    @Autowired
    private SitePublicationStorage publication;

    @BeforeEach
    void publishASite(@TempDir Path site) throws IOException {
        DocumentationBuild build = builds.start(PartKey.shellOf(Site.DEFAULT_SITE), BuildTrigger.IMPORT, "test",
                Instant.now(), null);
        Files.writeString(site.resolve("index.html"), "<html><body>Documentation</body></html>",
                StandardCharsets.UTF_8);
        // Not below /systems/: this fixture is the shell, and a part carrying a system owns that system's
        // subtree - so a system part another test class published would own this page rather than the shell,
        // and it would be served from a site that does not have it.
        Files.createDirectories(site.resolve("guide/api"));
        Files.writeString(site.resolve("guide/api/index.html"), "<html><body>The API of orders</body></html>",
                StandardCharsets.UTF_8);

        String prefix = Site.DEFAULT_SITE + "/" + build.id();
        publication.publish(new PartPublication(prefix, SharedAssets.prefixOf(Site.DEFAULT_SITE)), site);
        builds.succeeded(build.id(), prefix, 2, 100, 10, "digest", Instant.now());
    }

    /**
     * Including a page below an {@code api} segment: an ordinary arc42 URL, and the natural home of an uploaded API
     * microsite, which a chain deciding by a substring of the URL would answer with 401.
     */
    @Test
    void get_whenAPublishedPage_thenServedFromTheStorageWithoutAToken() {
        assertThat(mvc.get().uri("/"))
                .hasStatusOk()
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-cache")
                .bodyText().contains("Documentation");
        assertThat(mvc.get().uri("/guide/api/"))
                .hasStatusOk()
                .bodyText().contains("The API of orders");
    }
}
