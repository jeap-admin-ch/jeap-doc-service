package ch.admin.bit.jeap.doc.web.site;

import ch.admin.bit.jeap.doc.domain.BuildTrigger;
import ch.admin.bit.jeap.doc.domain.DocumentationBuild;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.SearchIndex;
import ch.admin.bit.jeap.doc.domain.SharedAssets;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import ch.admin.bit.jeap.doc.domain.port.PartPublication;
import ch.admin.bit.jeap.doc.domain.port.SearchIndexRepository;
import ch.admin.bit.jeap.doc.domain.port.SitePublicationStorage;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The search index as the reader's browser fetches it.
 * <p>
 * It is served like a page of the site - no token, same origin - and from a prefix of its own, because it
 * belongs to no part of the site and has a lifecycle none of them has.
 */
class SearchIndexServingIT extends DocServiceIntegrationTestBase {

    private static final String SITE = Site.DEFAULT_SITE;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private DocumentationBuildRepository builds;

    @Autowired
    private SearchIndexRepository indexes;

    @Autowired
    private SitePublicationStorage publication;

    @BeforeEach
    void publishASite(@TempDir Path site) throws IOException {
        publishShellOf(SITE, site);
    }

    /** A site with a front page and nothing else, so that it counts as published and serves its pages. */
    private void publishShellOf(String site, Path files) throws IOException {
        DocumentationBuild build =
                builds.start(PartKey.shellOf(site), BuildTrigger.IMPORT, "test", Instant.now(), null);
        Files.writeString(files.resolve("index.html"), "<html><body>Documentation</body></html>",
                StandardCharsets.UTF_8);
        Files.writeString(files.resolve("404.html"), "<html><body>Not found here</body></html>",
                StandardCharsets.UTF_8);
        String prefix = site + "/" + build.id();
        publication.publish(new PartPublication(prefix, SharedAssets.prefixOf(site)), files);
        builds.succeeded(build.id(), prefix, 1, 10, 1, "digest", Instant.now());
    }

    /**
     * The five files a browser needs before it can answer anything, and the chunks it then asks for. Only the
     * real context reads the current index from the database and its files from a prefix of their own; which
     * prefix a path is read from is {@code PublishedDocumentationTest}'s business, and which indexes the
     * retention keeps {@code SearchIndexingTest}'s.
     */
    @Test
    void get_whenAnIndexIsPublished_thenItsFilesAreServedWithoutAToken(@TempDir Path bundle) throws Exception {
        publishIndex(bundle, "en_current");

        assertThat(mvc.get().uri("/pagefind/pagefind-entry.json")).hasStatusOk().bodyText().contains("en_current");
        assertThat(mvc.get().uri("/pagefind/pagefind.js")).hasStatusOk();
        assertThat(mvc.get().uri("/pagefind/index/en_current.pf_index")).hasStatusOk();
        assertThat(mvc.get().uri("/pagefind/fragment/en_current.pf_fragment")).hasStatusOk();
    }

    /**
     * Writes a bundle of the shape Pagefind produces and publishes it as the current index.
     *
     * @param hash what the content-hashed names carry, so that one index can be told from another
     */
    private void publishIndex(Path published, String hash) throws IOException {
        // What is published holds nothing but pagefind/, so an object's key is the path a reader asks for.
        Path bundle = published.resolve(SearchIndex.DIRECTORY);
        Files.createDirectories(bundle);
        Files.writeString(bundle.resolve("pagefind-entry.json"),
                "{\"version\":\"1.5.2\",\"languages\":{\"en\":{\"hash\":\"" + hash + "\"}}}",
                StandardCharsets.UTF_8);
        Files.writeString(bundle.resolve("pagefind.js"), "export const search = () => {};",
                StandardCharsets.UTF_8);
        Files.writeString(bundle.resolve("wasm.en.pagefind"), "wasm", StandardCharsets.UTF_8);
        Files.createDirectories(bundle.resolve("index"));
        Files.writeString(bundle.resolve("index/" + hash + ".pf_index"), "chunk", StandardCharsets.UTF_8);
        Files.createDirectories(bundle.resolve("fragment"));
        Files.writeString(bundle.resolve("fragment/" + hash + ".pf_fragment"), "{}", StandardCharsets.UTF_8);

        long id = indexes.start(SITE, "test", Instant.now());
        String prefix = SearchIndex.prefixOf(SITE, id);
        publication.publish(new PartPublication(prefix, prefix), published);
        indexes.published(id, prefix, 42, Instant.now());
    }
}
