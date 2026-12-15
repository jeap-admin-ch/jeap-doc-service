package ch.admin.bit.jeap.doc.web.api.sites;

import ch.admin.bit.jeap.doc.domain.BuildProperties;
import ch.admin.bit.jeap.doc.domain.BuildRequest;
import ch.admin.bit.jeap.doc.domain.BuildRequestOutcome;
import ch.admin.bit.jeap.doc.domain.BuildState;
import ch.admin.bit.jeap.doc.domain.BuildTrigger;
import ch.admin.bit.jeap.doc.domain.DepartedParts;
import ch.admin.bit.jeap.doc.domain.DocumentationBuild;
import ch.admin.bit.jeap.doc.domain.DocumentationParts.PartState;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.SiteStatus;
import ch.admin.bit.jeap.doc.domain.port.PublishedPart;
import ch.admin.bit.jeap.doc.web.WebSliceTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * What the site administration answers: the mapping of the domain's answers onto status codes and documents,
 * and the clamp of a history's limit.
 * <p>
 * A slice, not a unit test: the path variables, the request parameter's default and conversion, the
 * {@code ResponseStatusException}s and the JSON of the records only act on a request that goes through Spring
 * MVC. Who may call which endpoint is {@code ApiAuthorizationMatrixWebTest}'s; the real queries behind a history
 * and a status are {@code BuildHistoryApiIT}'s, the request row a build ask leaves is {@code BuildTriggerApiIT}'s.
 */
class SiteAdminControllerWebTest extends WebSliceTestBase {

    private static final String SITE = "governance";
    private static final String UNKNOWN_SITE = "a-site-nobody-configured";

    private static final Site GOVERNANCE = new Site(SITE, "Governance", null, null, null, null, List.of(), false,
            false);
    private static final Site DEFAULT = new Site(Site.DEFAULT_SITE, "Documentation", null, null, null, null,
            List.of(new SiteEnvironment("dev", "dev", "Development", 1, false, true),
                    new SiteEnvironment("prod", "prod", "Production", 2, true, false)),
            true, false);

    private static final SitePart SHELL = new SitePart(PartKey.shellOf(SITE), "site", null, false, List.of(),
            List.of());
    private static final SitePart ORDERS = new SitePart(PartKey.of(SITE, "system-orders"), "system", null, true,
            List.of("dev"), List.of("/systems/orders/"));

    @Autowired
    private BuildProperties buildProperties;

    @BeforeEach
    void governanceIsConfigured() {
        when(sites.find(SITE)).thenReturn(Optional.of(GOVERNANCE));
        when(sites.ids()).thenReturn(Set.of(Site.DEFAULT_SITE, SITE));
        when(parts.of(SITE, SitePart.SHELL)).thenReturn(Optional.of(new PartState(SHELL, null, false)));
    }

    /**
     * An operator asking for everything gets the newest hundred rather than an error, and one asking for none
     * gets the newest one: the useful answer to a limit outside the range is the range.
     */
    @ParameterizedTest(name = "limit {0} -> {1}")
    @CsvSource(nullValues = "none", value = {"none, 20", "7, 7", "100000, 100", "0, 1", "-5, 1"})
    void history_whenALimitIsGiven_thenItIsBroughtIntoTheRange(String limit, int asked) {
        MockHttpServletRequestBuilder siteHistory = get(SiteApiPaths.BUILDS, SITE);
        MockHttpServletRequestBuilder partHistory = get(SiteApiPaths.PART_BUILDS, SITE, SitePart.SHELL);
        if (limit != null) {
            siteHistory.param("limit", limit);
            partHistory.param("limit", limit);
        }

        assertThat(mvc.perform(siteHistory.with(withRoles(sitesRole("read"))))).hasStatusOk();
        assertThat(mvc.perform(partHistory.with(withRoles(sitesRole("read"))))).hasStatusOk();

        verify(siteStatus).recentBuilds(SITE, asked);
        verify(parts).recentBuildsOf(SHELL.key(), asked);
    }

    /** The rows of a site-wide history cannot be told apart without the part, nor compared without the digest. */
    @Test
    void builds_thenEachRowSaysWhatRanForWhichPartAndWhatItsContentHashedTo() {
        when(siteStatus.recentBuilds(SITE, SiteAdminController.DEFAULT_HISTORY_LIMIT)).thenReturn(List.of(
                succeeded(8L, "system-orders"), succeeded(7L, SitePart.SHELL)));

        MvcTestResult result = mvc.perform(get(SiteApiPaths.BUILDS, SITE).with(withRoles(sitesRole("read"))));

        assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                [{"id":8,"part":"system-orders","trigger":"UPLOAD","state":"SUCCEEDED",
                  "startedAt":"2026-08-21T08:59:00Z","finishedAt":"2026-08-21T08:59:05Z","durationMillis":5000,
                  "instance":"doc-service-1","objectPrefix":"governance/8","pageCount":3,"sizeInBytes":512,
                  "docusaurusMillis":100,"contentDigest":"digest","failureReason":null},
                 {"id":7,"part":"shell","trigger":"UPLOAD","state":"SUCCEEDED",
                  "startedAt":"2026-08-21T08:59:00Z","finishedAt":"2026-08-21T08:59:05Z","durationMillis":5000,
                  "instance":"doc-service-1","objectPrefix":"governance/7","pageCount":3,"sizeInBytes":512,
                  "docusaurusMillis":100,"contentDigest":"digest","failureReason":null}]""");
    }

    @Test
    void build_thenTheOneBuildWithWhatWentWrongWithIt() {
        when(siteStatus.build(SITE, 7L)).thenReturn(Optional.of(failed(7L)));

        MvcTestResult result = mvc.perform(get(SiteApiPaths.BUILD, SITE, 7).with(withRoles(sitesRole("read"))));

        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"id":7,"part":"shell","trigger":"MANUAL","state":"FAILED","instance":"doc-service-1",
                 "durationMillis":11000,"failureReason":"Docusaurus exited with 1","contentDigest":null}""");
    }

    /**
     * The identifiers come from one sequence shared by every site, so the build is looked up within the site of
     * the URL, and one the site does not have is a 404. That the lookup really is within the site is
     * {@code DocumentationBuildRepositoryAdapterTest}'s.
     */
    @Test
    void build_whenTheSiteHasNoSuchBuild_thenNotFound() {
        when(sites.find(Site.DEFAULT_SITE)).thenReturn(Optional.of(DEFAULT));

        assertThat(mvc.perform(get(SiteApiPaths.BUILD, Site.DEFAULT_SITE, 7).with(withRoles(sitesRole("read")))))
                .hasStatus(404);

        verify(siteStatus).build(Site.DEFAULT_SITE, 7L);
    }

    /**
     * A site is configuration, so asking for one that is not there is a typo in the request rather than
     * something that might appear later - and the answer names the sites that are. Without it, a history would
     * answer an empty list for a site that will never exist.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("requestsForAnUnknownSite")
    void anEndpoint_whenTheSiteIsNotConfigured_thenNotFoundAndNothingIsAskedFor(
            String description, MockHttpServletRequestBuilder request) {
        MvcTestResult result = mvc.perform(request.with(withRoles(sitesRole("read"), sitesRole("admin"))));

        assertThat(result).hasStatus(404);
        assertThat(result.getMvcResult().getResolvedException())
                .hasMessageContaining("does not configure a documentation site " + UNKNOWN_SITE)
                .hasMessageContaining(SITE);
        verifyNoInteractions(buildTrigger, departedParts);
    }

    static Stream<Arguments> requestsForAnUnknownSite() {
        return Stream.of(
                Arguments.of("the site's status", get(SiteApiPaths.SITE, UNKNOWN_SITE)),
                Arguments.of("its history", get(SiteApiPaths.BUILDS, UNKNOWN_SITE)),
                Arguments.of("one build", get(SiteApiPaths.BUILD, UNKNOWN_SITE, 7)),
                Arguments.of("its parts", get(SiteApiPaths.PARTS, UNKNOWN_SITE)),
                Arguments.of("a part's history", get(SiteApiPaths.PART_BUILDS, UNKNOWN_SITE, SitePart.SHELL)),
                Arguments.of("a build of the site", post(SiteApiPaths.BUILDS, UNKNOWN_SITE)),
                Arguments.of("a build of a part", post(SiteApiPaths.PART_BUILDS, UNKNOWN_SITE, SitePart.SHELL)),
                Arguments.of("removing a part", delete(SiteApiPaths.PART, UNKNOWN_SITE, "system-gone")));
    }

    /**
     * A part this site is not published as is a 404 rather than an empty list - including a well-formed
     * {@code system-<slug>} whose system no environment's model knows, which is a part nothing builds.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("requestsForAnUnknownPart")
    void aPartEndpoint_whenThePartIsNotOneOfTheSites_thenNotFoundAndNothingIsAskedFor(
            String description, MockHttpServletRequestBuilder request) {
        assertThat(mvc.perform(request.with(withRoles(sitesRole("read"), sitesRole("admin"))))).hasStatus(404);

        verifyNoInteractions(buildTrigger);
    }

    static Stream<Arguments> requestsForAnUnknownPart() {
        return Stream.of(
                Arguments.of("a part's history", get(SiteApiPaths.PART_BUILDS, SITE, "system-nobody-documents")),
                Arguments.of("a build of a part", post(SiteApiPaths.PART_BUILDS, SITE, "not-a-part-of-anything")));
    }

    /**
     * A part the site still has is never removed, and the answer tells "this system is still in the model"
     * (409) from "you may not" (403) and from "try again, nothing was deleted" (503).
     */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"REMOVED, 204", "STILL_A_PART, 409", "NOTHING_TO_REMOVE, 404", "NOT_REMOVED, 503"})
    void removePart_thenTheAnswerSaysWhatBecameOfTheRemoval(DepartedParts.Removal removal, int status) {
        when(departedParts.removeNow(GOVERNANCE, "system-gone")).thenReturn(removal);

        assertThat(mvc.perform(delete(SiteApiPaths.PART, SITE, "system-gone").with(withRoles(sitesRole("admin")))))
                .hasStatus(status);
    }

    @Test
    void requestBuild_thenAcceptedWithHowManyPartsWereAskedForAndWhenAnInstanceLooks() {
        when(buildTrigger.requestEveryPart(SITE)).thenReturn(List.of(SHELL, ORDERS));

        MvcTestResult result = mvc.perform(post(SiteApiPaths.BUILDS, SITE).with(withRoles(sitesRole("admin"))));

        assertThat(result).hasStatus(202).bodyJson().isStrictlyEqualTo("""
                {"site":"governance","partsRequested":2,"picksUpWithinSeconds":%d}"""
                .formatted(buildProperties.getPollInterval().toSeconds()));
    }

    /**
     * The collapsing rule: however often a part is asked for, it is built once. An ask that joins a request
     * already pending says it did not create it, and answers with the first one's timestamp - which is when the
     * build will happen.
     */
    @ParameterizedTest(name = "created: {0}")
    @CsvSource({"true", "false"})
    void requestPartBuild_thenAcceptedWithThePendingRequest(boolean created) {
        BuildRequest pending = new BuildRequest(SHELL.key(), NOW.minusSeconds(30), BuildTrigger.MANUAL, null, true);
        when(buildTrigger.requestBecauseAnOperatorAsked(SHELL.key()))
                .thenReturn(new BuildRequestOutcome(created, pending));

        MvcTestResult result = mvc.perform(post(SiteApiPaths.PART_BUILDS, SITE, SitePart.SHELL)
                .with(withRoles(sitesRole("admin"))));

        assertThat(result).hasStatus(202).bodyJson().isStrictlyEqualTo("""
                {"site":"governance","part":"shell","requested":%s,"trigger":"MANUAL",
                 "pendingSince":"2026-08-21T08:59:30Z","picksUpWithinSeconds":%d}"""
                .formatted(created, buildProperties.getPollInterval().toSeconds()));
    }

    /** What each part carries, how old what it published is, and whether it is owed a build. */
    @Test
    void parts_thenEachWithWhatItCarriesAndHowOldItsPublicationIs() {
        when(parts.of(SITE)).thenReturn(Optional.of(List.of(
                new PartState(SHELL, new PublishedPart(SitePart.SHELL, "governance/7", NOW.minusSeconds(90),
                        "digest", 3), false),
                new PartState(ORDERS, null, true))));

        MvcTestResult result = mvc.perform(get(SiteApiPaths.PARTS, SITE).with(withRoles(sitesRole("read"))));

        assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                [{"part":"shell","documents":"site","routePrefixes":[],"environments":[],
                  "publishedAt":"2026-08-21T08:58:30Z","ageSeconds":90,"contentDigest":"digest","owedABuild":false},
                 {"part":"system-orders","documents":"system","routePrefixes":["/systems/orders/"],
                  "environments":["dev"],"publishedAt":null,"ageSeconds":null,"contentDigest":null,
                  "owedABuild":true}]""");
    }

    /**
     * The configured intention next to what happened: a site with no schedule that nothing uploads to is
     * behaving exactly as configured, and nothing else on the status would say so. The published build is the
     * newest success, so a failure behind it shows only as the last build.
     */
    @Test
    void sites_thenEachWithWhatItIsConfiguredToDoAndWhatHappenedToIt() {
        DocumentationBuild running = new DocumentationBuild(9L, Site.DEFAULT_SITE, SitePart.SHELL,
                BuildTrigger.UPLOAD, BuildState.RUNNING, NOW.minusSeconds(4), null, "doc-service-2", null, 0, 0,
                0, null, null);
        when(siteStatus.all()).thenReturn(List.of(
                new SiteStatus(DEFAULT,
                        new BuildRequest(PartKey.shellOf(Site.DEFAULT_SITE), NOW.minusSeconds(30),
                                BuildTrigger.IMPORT, null, false),
                        List.of(running), succeeded(7L, SitePart.SHELL), failed(8L)),
                new SiteStatus(GOVERNANCE, null, List.of(), null, null)));

        MvcTestResult result = mvc.perform(get(SiteApiPaths.SITES).with(withRoles(sitesRole("read"))));

        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                [{"site":"default","title":"Documentation","publishOnUpload":true,"perEnvironment":true,
                  "environments":["dev","prod"],
                  "pending":{"since":"2026-08-21T08:59:30Z","trigger":"IMPORT"},
                  "running":[{"id":9,"state":"RUNNING","instance":"doc-service-2","durationMillis":4000,
                              "finishedAt":null}],
                  "published":{"id":7,"state":"SUCCEEDED"},
                  "lastBuild":{"id":8,"state":"FAILED","failureReason":"Docusaurus exited with 1"}},
                 {"site":"governance","title":"Governance","publishOnUpload":false,"perEnvironment":false,
                  "environments":[],"pending":null,"running":[],"published":null,"lastBuild":null}]""");
    }

    @Test
    void site_thenTheStatusOfThatSiteAlone() {
        when(siteStatus.of(SITE)).thenReturn(Optional.of(new SiteStatus(GOVERNANCE, null, List.of(), null, null)));

        MvcTestResult result = mvc.perform(get(SiteApiPaths.SITE, SITE).with(withRoles(sitesRole("read"))));

        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"site":"governance","perEnvironment":false,"environments":[],"published":null}""");
    }

    private static DocumentationBuild succeeded(long id, String part) {
        return new DocumentationBuild(id, SITE, part, BuildTrigger.UPLOAD, BuildState.SUCCEEDED,
                NOW.minusSeconds(60), NOW.minusSeconds(55), "doc-service-1", SITE + "/" + id, 3, 512, 100, null,
                "digest");
    }

    private static DocumentationBuild failed(long id) {
        return new DocumentationBuild(id, SITE, SitePart.SHELL, BuildTrigger.MANUAL, BuildState.FAILED,
                NOW.minusSeconds(60), NOW.minusSeconds(49), "doc-service-1", null, 0, 0, 0,
                "Docusaurus exited with 1", null);
    }
}
