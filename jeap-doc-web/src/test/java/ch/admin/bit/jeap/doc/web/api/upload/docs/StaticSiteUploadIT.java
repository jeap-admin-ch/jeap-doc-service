package ch.admin.bit.jeap.doc.web.api.upload.docs;

import ch.admin.bit.jeap.doc.domain.BuildRequest;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.custom.CustomPage;
import ch.admin.bit.jeap.doc.domain.custom.CustomSet;
import ch.admin.bit.jeap.doc.domain.custom.CustomSetKey;
import ch.admin.bit.jeap.doc.domain.port.CustomDocumentationRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import ch.admin.bit.jeap.doc.web.api.upload.UploadPaths;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.uploadOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * The tree of a static site, uploaded for the site itself: it names no system and is the site's documentation
 * as it is.
 * <p>
 * An integration test, because it is the only flow that persists a site's subject naming no system and asks
 * for a build of the site's shell part, through a configured static content source. The refusals and roles
 * around it are the upload slice's, {@code SiteUploadRulesTest}'s and {@code DocumentationPlacementTest}'s.
 */
class StaticSiteUploadIT extends DocServiceIntegrationTestBase {

    /** Declared in the test configuration, and written to by no other class. */
    private static final String HANDBOOK = "static-upload-handbook";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private CustomDocumentationRepository documentation;

    @Autowired
    private DocumentationBuildRequestRepository requests;

    @Test
    void upload_thenTheTreeIsTheSitesDocumentationAsItIs() {
        UUID uploadId = UUID.randomUUID();

        assertThat(mvc.perform(uploadOf(uploadId, siteDocs(HANDBOOK), bundleOf(Map.of(
                        "index.md", "# Handbook\n",
                        "intro/_category_.json", "{\"label\": \"Introduction\"}",
                        "intro/why.md", "# Why\n")))
                .with(siteRole())))
                .hasStatus(201);

        CustomSet set = documentation.find(CustomSetKey.ofSite(HANDBOOK)).orElseThrow();
        assertThat(set.pages()).extracting(CustomPage::path)
                .containsExactlyInAnyOrder("index.md", "intro/_category_.json", "intro/why.md");
        assertThat(set.subject().system()).isNull();
        assertThat(requests.pending()).extracting(BuildRequest::part)
                .describedAs("the upload asks for the site's one part").contains(PartKey.shellOf(HANDBOOK));
        assertThat(mvc.perform(get(UploadPaths.DOCS + "/{uploadId}", uploadId).param("site", HANDBOOK)
                .with(siteRole())))
                .describedAs("and its status is read for the site").hasStatus(200);
    }

    private static RequestPostProcessor siteRole() {
        return authentication(tokenWithRoles(siteUploadsRole(HANDBOOK)));
    }

    /** The parameters of a static site's tree, as its doc workflow sends them: no system and no template. */
    private static Map<String, String> siteDocs(String site) {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("site", site);
        parameters.put("type", "site-docs");
        parameters.put("source-format", "markdown");
        parameters.put("source-repository", "ssh://git@bitbucket.example.ch/handbook/handbook.git");
        parameters.put("source-revision", "9a1c2f8");
        parameters.put("source-ref", "main");
        parameters.put("source-timestamp", "2026-08-21T09:12:00+02:00");
        return parameters;
    }

    private static byte[] bundleOf(Map<String, String> files) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, String> file : files.entrySet()) {
                ZipEntry entry = new ZipEntry(file.getKey());
                entry.setTime(0L);
                zip.putNextEntry(entry);
                zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }
}
