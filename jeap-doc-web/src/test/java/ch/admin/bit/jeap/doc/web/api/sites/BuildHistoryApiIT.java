package ch.admin.bit.jeap.doc.web.api.sites;

import ch.admin.bit.jeap.doc.domain.BuildTrigger;
import ch.admin.bit.jeap.doc.domain.DocumentationBuild;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * The record of what the generator has run, as an operator reads it back through the real queries.
 * <p>
 * An integration test because what is checked is the database's part of it: the history newest first, the
 * filter on one part and the published build being the newest success. What the endpoints answer otherwise,
 * the clamp of a limit and the 404s, is {@code SiteAdminControllerWebTest}'s; who may read is
 * {@code ApiAuthorizationMatrixWebTest}'s.
 * <p>
 * The site is {@code governance}, which other classes write builds to as well, so the rows of this test are
 * found by their identifiers and compared by order rather than by position.
 */
class BuildHistoryApiIT extends DocServiceIntegrationTestBase {

    private static final String SITE = "governance";
    private static final String INSTANCE = "build-history-it";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private DocumentationBuildRepository builds;

    /**
     * The site-wide history has every part's rows newest first, each naming its part and what its content
     * hashed to; a part's history has its own rows alone. The status publishes the newest success of the shell,
     * so a failure behind it is visible only as the last build - which is why both are on it.
     */
    @Test
    void builds_thenNewestFirstAndThePartsHistoryHasItsOwnRowsAlone() {
        DocumentationBuild older = finished(PartKey.shellOf(SITE), BuildTrigger.IMPORT);
        DocumentationBuild newer = finished(PartKey.shellOf(SITE), BuildTrigger.MANUAL);
        // This site reads no architecture model, so it has no such part to answer a history of, but the
        // site-wide history has the row.
        DocumentationBuild ofAnotherPart = finished(PartKey.of(SITE, "system-orders"), BuildTrigger.UPLOAD);
        Instant now = Instant.now();
        DocumentationBuild failed = builds.start(PartKey.shellOf(SITE), BuildTrigger.MANUAL, INSTANCE, now, null);
        builds.failed(failed.id(), "Docusaurus exited with 1", now.plusSeconds(11));

        MvcTestResult siteHistory = read(SiteApiPaths.BUILDS, SITE);
        assertThat(siteHistory).hasStatusOk();
        assertThat(siteHistory).bodyJson().extractingPath("$[*].id").asArray()
                .containsSubsequence(id(failed), id(ofAnotherPart), id(newer), id(older));
        String rowOfAnotherPart = "$[?(@.id == " + ofAnotherPart.id() + ")]";
        assertThat(siteHistory).bodyJson().extractingPath(rowOfAnotherPart + ".part").asArray()
                .containsExactly("system-orders");
        assertThat(siteHistory).bodyJson().extractingPath(rowOfAnotherPart + ".contentDigest").asArray()
                .containsExactly("digest");

        MvcTestResult partHistory = read(SiteApiPaths.PART_BUILDS, SITE, "shell");
        assertThat(partHistory).hasStatusOk();
        assertThat(partHistory).bodyJson().extractingPath("$[*].id").asArray()
                .containsSubsequence(id(failed), id(newer), id(older))
                .doesNotContain(id(ofAnotherPart));

        MvcTestResult status = read(SiteApiPaths.SITE, SITE);
        assertThat(status).hasStatusOk();
        assertThat(status).bodyJson().extractingPath("$.published.id").isEqualTo(id(newer));
        assertThat(status).bodyJson().extractingPath("$.published.objectPrefix").isEqualTo(SITE + "/" + newer.id());
        assertThat(status).bodyJson().extractingPath("$.lastBuild.id").isEqualTo(id(failed));
        assertThat(status).bodyJson().extractingPath("$.lastBuild.state").isEqualTo("FAILED");
        assertThat(status).bodyJson().extractingPath("$.lastBuild.failureReason")
                .isEqualTo("Docusaurus exited with 1");
    }

    private MvcTestResult read(String path, Object... variables) {
        return mvc.get().uri(path, variables).with(authentication(tokenWithRoles(sitesRole("read")))).exchange();
    }

    private DocumentationBuild finished(PartKey part, BuildTrigger trigger) {
        Instant now = Instant.now();
        DocumentationBuild build = builds.start(part, trigger, INSTANCE, now, null);
        builds.succeeded(build.id(), SITE + "/" + build.id(), 3, 512, 100, "digest", now.plusSeconds(5));
        return build;
    }

    /** JSON numbers this small are read back as integers. */
    private static int id(DocumentationBuild build) {
        return build.id().intValue();
    }
}
