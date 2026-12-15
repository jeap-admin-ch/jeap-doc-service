package ch.admin.bit.jeap.doc.web.api.sites;

import ch.admin.bit.jeap.doc.domain.BuildRequest;
import ch.admin.bit.jeap.doc.domain.BuildTrigger;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * Asking for documentation to be published.
 * <p>
 * A site is published as several builds, one per part, so there are two asks: one for the whole site, which
 * walks its parts and asks for the ones whose content has moved, and one for a single part, which asks
 * outright. Neither builds: what they leave behind is the same collapsing request every other trigger leaves,
 * which is what this test reads back. The suite runs with a poll interval longer than itself, so nothing
 * claims the request in between.
 * <p>
 * An integration test because the request row is written by the real adapter in the real transaction. What
 * the endpoints answer otherwise - the 404s, the 409 of a part the site still has, an ask that joins a pending
 * request - is {@code SiteAdminControllerWebTest}'s, and who may ask is {@code ApiAuthorizationMatrixWebTest}'s.
 */
class BuildTriggerApiIT extends DocServiceIntegrationTestBase {

    private static final String SITE = "governance";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private DocumentationBuildRequestRepository requests;

    /**
     * The upload tests leave requests behind and this context is shared, so the state this starts from is made
     * rather than assumed - and it is handed on clean as well.
     */
    @BeforeEach
    @AfterEach
    void withoutAStandingRequest() {
        // Every part of it, and not only its shell: these cases ask for parts by name, and a request left
        // behind by one of them is what the next one would read as its own.
        requests.pending().stream()
                .filter(request -> request.site().equals(SITE))
                .forEach(request -> requests.claim(request.part()));
    }

    /**
     * Asking for a site asks for every part of it, whether its content has moved or not - which is what to use
     * after changing the site template, when the content of a part is the same and nothing else would ask. One
     * part asked for outright leaves the same request, and is owed a build afterwards.
     */
    @Test
    void requestBuild_thenAcceptedAndEveryPartOrTheOneAskedForIsOwedAManualBuild() {
        MvcTestResult site = mvc.post().uri(SiteApiPaths.BUILDS, SITE).with(adminRole()).exchange();
        assertThat(site).hasStatus(202);
        assertThat(site).bodyJson().extractingPath("$.site").isEqualTo(SITE);
        assertThat(site).bodyJson().extractingPath("$.partsRequested").isEqualTo(1);
        assertThat(standingRequest()).isNotNull()
                .extracting(BuildRequest::trigger).isEqualTo(BuildTrigger.MANUAL);

        withoutAStandingRequest();

        MvcTestResult part = mvc.post().uri(SiteApiPaths.PART_BUILDS, SITE, "shell").with(adminRole()).exchange();
        assertThat(part).hasStatus(202);
        assertThat(part).bodyJson().extractingPath("$.requested").isEqualTo(true);
        assertThat(part).bodyJson().extractingPath("$.trigger").isEqualTo("MANUAL");
        assertThat(standingRequest()).isNotNull()
                .extracting(BuildRequest::trigger).isEqualTo(BuildTrigger.MANUAL);

        MvcTestResult parts = mvc.get().uri(SiteApiPaths.PARTS, SITE)
                .with(authentication(tokenWithRoles(sitesRole("read")))).exchange();
        assertThat(parts).hasStatusOk();
        assertThat(parts).bodyJson().extractingPath("$[0].part").isEqualTo("shell");
        assertThat(parts).bodyJson().extractingPath("$[0].owedABuild").isEqualTo(true);
    }

    private BuildRequest standingRequest() {
        return requests.pending().stream()
                .filter(request -> request.site().equals(SITE))
                .findFirst()
                .orElse(null);
    }

    private static RequestPostProcessor adminRole() {
        return authentication(tokenWithRoles(sitesRole("admin")));
    }
}
