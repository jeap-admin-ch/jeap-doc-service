package ch.admin.bit.jeap.doc.web.site.browser;

import ch.admin.bit.jeap.doc.domain.DisplayTime;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static ch.admin.bit.jeap.doc.web.site.browser.ImportedData.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * <b>The deployment and the governance excerpt, as the reader sees them.</b>
 * <p>
 * The architecture pages carry only a placeholder; the excerpts are fetched by the page, once it has hydrated, from
 * the running service's {@code /ui-api} - under the site's Content-Security-Policy and without a token - and
 * rendered in every environment tree. What the service answers, and how the answer is turned into rows, are
 * tested below this: {@code DeploymentExcerptsTest}, {@code DeploymentExcerptControllerTest}, their governance
 * twins and {@code excerpts.test.mjs}.
 * <p>
 * The pages are the fixture's, the data is what the imports store, and the deployment links lead into the
 * deployment site generated beside it - see {@link ImportedData}. The component page also shows when its
 * component was last seen, read the same way.
 */
class ExcerptBrowserIT extends SiteBrowserTestBase {

    private static final String SYSTEM_PAGE = "/systems/" + REACTING_SYSTEM + "/";
    private static final String COMPONENT_PAGE = "/systems/" + REACTING_SYSTEM
            + "/system-architecture/building-block-view/components/" + REACTING_COMPONENT + "/";
    private static final String SYSTEM_WITHOUT_DATA_PAGE = "/systems/" + OTHER_SYSTEM + "/";
    private static final String CHANGING_PAGE = "/systems/" + CHANGING_SYSTEM + "/";

    private static final String DEPLOYMENT_ROOT = "/site/" + DEPLOYMENT_SITE;
    private static final String GOVERNANCE_ROOT = "/site/" + GOVERNANCE_SITE;

    private static final String DEPLOYMENTS_REQUEST = "/ui-api/excerpts/deployments?component=" + REACTING_COMPONENT
                                                      + "&component=" + BUSY_COMPONENT;
    private static final String GOVERNANCE_REQUEST = "/ui-api/excerpts/governance/systems?system=" + REACTING_SYSTEM;

    @Autowired
    private ApplicationContext application;

    private ImportedData imported;

    @Override
    protected void prepareWhatIsServed() {
        super.prepareWhatIsServed();
        imported = new ImportedData(application);
        imported.prepareFor(getClass());
    }

    @AfterAll
    static void forgetTheImportedData(@Autowired ApplicationContext context) {
        ImportedData.forget(context);
    }

    // ------------------------------------------------------------------------------------------------------
    // The deployment excerpt.
    // ------------------------------------------------------------------------------------------------------

    /**
     * The system page: a column per environment of the site in its order, the page's own marked, a row per
     * component with its current versions - shortened where they carry a build time, marked where they differ
     * from production - and the system's last deployment. Read once, for all components, without a token.
     */
    @Test
    void theSystemPageShowsTheCurrentVersionPerEnvironment() {
        List<Request> excerptRequests = requestsTo("/ui-api/excerpts/deployments");

        open(SYSTEM_PAGE);

        Locator excerpt = deploymentExcerpt();
        PlaywrightAssertions.assertThat(excerpt).isVisible();
        PlaywrightAssertions.assertThat(excerpt.locator("header"))
                .containsText("live · from the deployments site · current version per environment");
        PlaywrightAssertions.assertThat(excerpt.locator("thead th")).hasText(new String[]{
                "Component", "Development", "Reference", "Acceptance", "Production (current environment)"});

        Locator rows = excerpt.locator("tbody tr");
        PlaywrightAssertions.assertThat(rows).hasCount(2);
        Locator dispatch = rows.nth(0).locator("td");
        PlaywrightAssertions.assertThat(dispatch.nth(0)).hasText(REACTING_COMPONENT);
        PlaywrightAssertions.assertThat(dispatch.nth(1)).hasText("–");
        PlaywrightAssertions.assertThat(dispatch.nth(2)).containsText("1.3.0");
        PlaywrightAssertions.assertThat(dispatch.nth(2)).containsText("≠ prod");
        PlaywrightAssertions.assertThat(dispatch.nth(2))
                .containsText("build 18.11. · deployed " + shortDate(ON_REF));
        PlaywrightAssertions.assertThat(dispatch.nth(2).locator("[title='" + BUILT_VERSION + "']")).hasCount(1);
        PlaywrightAssertions.assertThat(dispatch.nth(3)).hasText("–");
        PlaywrightAssertions.assertThat(dispatch.nth(4)).containsText("1.2.0");
        PlaywrightAssertions.assertThat(dispatch.nth(4)).not().containsText("≠");
        PlaywrightAssertions.assertThat(dispatch.nth(4)).containsText("deployed " + shortDate(ON_PROD));
        Locator printer = rows.nth(1).locator("td");
        PlaywrightAssertions.assertThat(printer.nth(0)).hasText(BUSY_COMPONENT);
        PlaywrightAssertions.assertThat(printer.nth(2)).hasText("–");
        PlaywrightAssertions.assertThat(printer.nth(4)).containsText(HASHED_VERSION);
        // A version with a commit hash breaks within its cell: the table stays inside the excerpt's box.
        assertThat((Boolean) excerpt.evaluate("box => box.querySelector('table').getBoundingClientRect().right"
                                              + " <= box.getBoundingClientRect().right + 0.5")).isTrue();
        // A system's page has no table of contents: its few headings are in view, beside its tables.
        PlaywrightAssertions.assertThat(page.locator(".table-of-contents")).hasCount(0);

        PlaywrightAssertions.assertThat(excerpt).containsText("Last deployment: " + REACTING_COMPONENT + " "
                                                              + BUILT_VERSION + " on Production · "
                                                              + dateTime(RUNNING) + " · ⏳ running");
        // The components belong to two systems of the deployment log, and each is linked.
        PlaywrightAssertions.assertThat(excerpt.locator("footer"))
                .containsText(REACTING_SYSTEM + " on the deployments site →");
        PlaywrightAssertions.assertThat(excerpt.locator("footer"))
                .containsText(OPS_SYSTEM + " on the deployments site →");

        assertThat(excerptRequests).hasSize(1);
        assertThat(excerptRequests.getFirst().url()).endsWith(DEPLOYMENTS_REQUEST);
        assertThat(excerptRequests.getFirst().headers()).doesNotContainKey("authorization");
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * The component page: the current version per environment with its deployment, and the latest deployments in
     * every state, the newest first. And, read live as well, when the component was last seen - three weeks ago,
     * so the page warns.
     */
    @Test
    void theComponentPageShowsItsVersionsAndLatestDeployments() {
        open(COMPONENT_PAGE);

        Locator excerpt = deploymentExcerpt();
        PlaywrightAssertions.assertThat(excerpt.locator("header")).containsText("live · from the deployments site");
        Locator tables = excerpt.locator("table");
        PlaywrightAssertions.assertThat(tables).hasCount(2);
        PlaywrightAssertions.assertThat(tables.nth(0).locator("thead th"))
                .hasText(new String[]{"Environment", "Current version", "Deployed", "State"});
        // A row per environment of the site, in its order.
        Locator current = tables.nth(0).locator("tbody tr");
        PlaywrightAssertions.assertThat(current).hasCount(4);
        PlaywrightAssertions.assertThat(current.nth(1)).containsText("Reference");
        PlaywrightAssertions.assertThat(current.nth(1)).containsText(BUILT_VERSION);
        PlaywrightAssertions.assertThat(current.nth(1)).containsText(dateTime(ON_REF));
        PlaywrightAssertions.assertThat(current.nth(1)).containsText("✅ success");
        PlaywrightAssertions.assertThat(current.nth(3)).containsText("Production (current environment)");
        PlaywrightAssertions.assertThat(current.nth(3)).containsText("1.2.0");

        PlaywrightAssertions.assertThat(excerpt.locator("h4")).hasText("Last deployments");
        Locator latest = tables.nth(1).locator("tbody tr");
        PlaywrightAssertions.assertThat(latest).hasCount(5);
        PlaywrightAssertions.assertThat(latest.nth(0)).containsText("⏳ running");
        PlaywrightAssertions.assertThat(latest.nth(0)).containsText("Production");
        PlaywrightAssertions.assertThat(latest.nth(1)).containsText("❌ failed");
        PlaywrightAssertions.assertThat(latest.nth(1)).containsText("1.3.1");
        PlaywrightAssertions.assertThat(latest.nth(2)).containsText("✅ success");
        PlaywrightAssertions.assertThat(latest.nth(2)).containsText("Reference");
        PlaywrightAssertions.assertThat(latest.nth(3)).containsText("1.2.0");
        PlaywrightAssertions.assertThat(latest.nth(4)).containsText("Development");
        PlaywrightAssertions.assertThat(latest.nth(4)).containsText("1.0.0 (undeployed)");

        PlaywrightAssertions.assertThat(excerpt.locator("footer"))
                .containsText(REACTING_COMPONENT + " on the deployments site →");
        // Left out of the search index, should it ever be rendered on the server.
        PlaywrightAssertions.assertThat(excerpt).hasAttribute("data-pagefind-ignore", "all");

        Locator lastSeen = page.locator("[data-jeap-last-seen]");
        PlaywrightAssertions.assertThat(lastSeen).hasCount(1);
        PlaywrightAssertions.assertThat(lastSeen.locator("p").first())
                .hasText("Last seen: " + DisplayTime.of(LAST_SEEN));
        PlaywrightAssertions.assertThat(lastSeen.locator(".theme-admonition-warning"))
                .containsText("Not seen recently");
        PlaywrightAssertions.assertThat(lastSeen).hasAttribute("data-pagefind-ignore", "all");
        // The placeholder fence is gone once the page has rendered.
        PlaywrightAssertions.assertThat(page.locator("code.language-jeap-last-seen, pre.language-jeap-last-seen"))
                .hasCount(0);
        assertNothingWentWrongInTheBrowser();
    }

    /** Every environment tree carries the excerpt, with its own environment marked. */
    @Test
    void everyEnvironmentTreeShowsItWithItsOwnEnvironmentMarked() {
        open(referenceTree() + SYSTEM_PAGE);

        PlaywrightAssertions.assertThat(deploymentExcerpt().locator("thead th")).hasText(new String[]{
                "Component", "Development", "Reference (current environment)", "Acceptance", "Production"});
        PlaywrightAssertions.assertThat(governanceExcerpt()).containsText("🟡 72 %");
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * Every link of the excerpt lands on a page of the deployment site that was generated beside it - the pages
     * its newest publication wrote.
     */
    @Test
    void everyLinkLeadsToAPageOfTheDeploymentSite() {
        open(SYSTEM_PAGE);
        Locator excerpt = deploymentExcerpt();
        PlaywrightAssertions.assertThat(excerpt).isVisible();
        Map<String, String> links = new LinkedHashMap<>();
        links.put("heading", excerpt.locator("header h3 a").getAttribute("href"));
        links.put("component", excerpt.locator("tbody tr").nth(0).locator("td a").first().getAttribute("href"));
        links.put("version", excerpt.locator("tbody tr").nth(0).locator("td").nth(4).locator("a").first()
                .getAttribute("href"));

        assertThat(links).containsExactly(
                Map.entry("heading", DEPLOYMENT_ROOT + "/systems/" + REACTING_SYSTEM + "/"),
                Map.entry("component", DEPLOYMENT_ROOT + "/systems/" + REACTING_SYSTEM + "/components/"
                                       + REACTING_COMPONENT + "/"),
                Map.entry("version", DEPLOYMENT_ROOT + "/deployment/?id=" + PREFIX + "dispatch-PROD-1"));

        for (Map.Entry<String, String> link : links.entrySet()) {
            Response served = open(link.getValue());
            assertThat(served.status()).describedAs(link.getKey()).isEqualTo(200);
            PlaywrightAssertions.assertThat(page.locator("article h1").first()).isVisible();
            PlaywrightAssertions.assertThat(page.getByText("Page Not Found")).hasCount(0);
        }
        assertNothingWentWrongInTheBrowser();
    }

    /** A failed answer shows nothing - no frame, no message - and the page is as it was. */
    @Test
    void aFailedAnswerShowsNone() {
        page.route("**/ui-api/excerpts/deployments?**", route -> route.fulfill(new Route.FulfillOptions()
                .setStatus(500).setContentType("application/json").setBody("{}")));
        try {
            Response answered = page.waitForResponse(
                    response -> response.url().contains("/ui-api/excerpts/deployments"),
                    () -> open(SYSTEM_PAGE));

            assertThat(answered.status()).isEqualTo(500);
            PlaywrightAssertions.assertThat(page.locator("article h1").first()).hasText(REACTING_SYSTEM);
            PlaywrightAssertions.assertThat(deploymentExcerpt()).hasCount(0);
            assertThat(pageErrors).isEmpty();
        } finally {
            page.unrouteAll();
        }
    }

    /**
     * <b>Live, without a rebuild.</b> A new deployment is stored, nothing is generated, and the page shows it the
     * next time it is opened.
     */
    @Test
    void aNewDeploymentShowsWithoutRebuildingThePage() {
        imported.deployment(CHANGING_SYSTEM, CHANGING_COMPONENT, "intake-REF-" + UUID.randomUUID(), "STARTED", Instant.now(),
                "REF", "1.4.0", false);

        open(CHANGING_PAGE);

        PlaywrightAssertions.assertThat(deploymentExcerpt())
                .containsText("Last deployment: " + CHANGING_COMPONENT + " 1.4.0 on Reference");
        PlaywrightAssertions.assertThat(deploymentExcerpt()).containsText("⏳ running");
        assertNothingWentWrongInTheBrowser();
    }

    // ------------------------------------------------------------------------------------------------------
    // The governance excerpt.
    // ------------------------------------------------------------------------------------------------------

    /**
     * The system page: the system's score with its marker, trend and history, the scoring time, and a row per
     * component - the weakest first - with the rules it fails. Read once, without a token.
     */
    @Test
    void theSystemPageShowsTheSystemsScoreAndItsComponents() {
        List<Request> excerptRequests = requestsTo("/ui-api/excerpts/governance/");

        open(SYSTEM_PAGE);

        Locator excerpt = governanceExcerpt();
        PlaywrightAssertions.assertThat(excerpt).isVisible();
        PlaywrightAssertions.assertThat(excerpt).containsText("🟡 72 %");
        PlaywrightAssertions.assertThat(excerpt).containsText("↓ down");
        PlaywrightAssertions.assertThat(excerpt).containsText("last 14 days");
        PlaywrightAssertions.assertThat(excerpt).containsText("scoring run of");
        PlaywrightAssertions.assertThat(excerpt.locator("svg polyline")).hasCount(1);

        Locator rows = excerpt.locator("tbody tr");
        PlaywrightAssertions.assertThat(rows).hasCount(2);
        PlaywrightAssertions.assertThat(rows.nth(0)).containsText(REACTING_COMPONENT);
        PlaywrightAssertions.assertThat(rows.nth(0)).containsText("🟡 60");
        PlaywrightAssertions.assertThat(rows.nth(0))
                .containsText("2 · Component Consumes Signed Messages, Dependencies are kept current");
        PlaywrightAssertions.assertThat(rows.nth(1)).containsText(BUSY_COMPONENT);
        PlaywrightAssertions.assertThat(rows.nth(1)).containsText("🟢 95");

        PlaywrightAssertions.assertThat(excerpt.locator("footer"))
                .containsText(REACTING_SYSTEM + " on the governance site →");
        PlaywrightAssertions.assertThat(excerpt.locator("footer")).containsText("Rules overview →");

        assertThat(excerptRequests).hasSize(1);
        assertThat(excerptRequests.getFirst().url()).endsWith(GOVERNANCE_REQUEST);
        assertThat(excerptRequests.getFirst().headers()).doesNotContainKey("authorization");
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * The component page: its own score, and the rules it fails with the shortened comment and since when - the
     * full list of details is on the governance site.
     */
    @Test
    void theComponentPageShowsTheRulesTheComponentFails() {
        open(COMPONENT_PAGE);

        Locator excerpt = governanceExcerpt();
        PlaywrightAssertions.assertThat(excerpt).containsText("🟡 60 %");
        Locator rows = excerpt.locator("tbody tr");
        PlaywrightAssertions.assertThat(rows).hasCount(2);
        PlaywrightAssertions.assertThat(rows.nth(0)).containsText("Component Consumes Signed Messages");
        PlaywrightAssertions.assertThat(rows.nth(0)).containsText("❌ Non-compliant");
        PlaywrightAssertions.assertThat(rows.nth(0)).containsText(COMMENT + ": topic shipping-dispatched + 1 more");
        PlaywrightAssertions.assertThat(rows.nth(0)).containsText("20.10.2026");
        PlaywrightAssertions.assertThat(excerpt).containsText("3 further rules compliant, 1 paused or disabled.");
        PlaywrightAssertions.assertThat(excerpt.locator("footer"))
                .containsText(REACTING_COMPONENT + " on the governance site →");
        PlaywrightAssertions.assertThat(excerpt).hasAttribute("data-pagefind-ignore", "all");
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * The excerpt links into the governance site, under the base URL the page was built for, and following a
     * link stays in the reader's tab. That every link is a route the site writes is
     * {@code GovernanceExcerptLinksTest}'s business; the governance site is not generated here.
     */
    @Test
    void theLinksLeadIntoTheGovernanceSiteInTheReadersTab() {
        open(SYSTEM_PAGE);
        Locator excerpt = governanceExcerpt();
        PlaywrightAssertions.assertThat(excerpt).isVisible();
        Map<String, String> links = new LinkedHashMap<>();
        links.put("heading", excerpt.locator("header h3 a").getAttribute("href"));
        links.put("component", excerpt.locator("tbody tr").nth(0).locator("td a").first().getAttribute("href"));
        links.put("rule", excerpt.locator("tbody tr").nth(0).locator("td").nth(2).locator("a").first()
                .getAttribute("href"));
        links.put("rules overview", excerpt.locator("footer a", new Locator.LocatorOptions()
                .setHasText("Rules overview")).getAttribute("href"));

        assertThat(links).containsExactly(
                Map.entry("heading", GOVERNANCE_ROOT + "/systems/" + REACTING_SYSTEM + "/"),
                Map.entry("component", GOVERNANCE_ROOT + "/systems/" + REACTING_SYSTEM + "/" + REACTING_COMPONENT
                                       + "/"),
                Map.entry("rule", GOVERNANCE_ROOT + "/rules/signed-messages/"),
                Map.entry("rules overview", GOVERNANCE_ROOT + "/rules/"));
        assertNothingWentWrongInTheBrowser();

        excerpt.locator("tbody tr").nth(0).locator("td a").first().click();
        page.waitForURL(url -> url.endsWith(links.get("component")));
        assertThat(context.pages()).hasSize(1);
    }

    /**
     * <b>Live, without a rebuild.</b> A new scoring run is stored, nothing is generated, and the page shows the
     * new score the next time it is opened.
     */
    @Test
    void aNewScoringRunShowsWithoutRebuildingThePage() {
        imported.storeTheScoringRun(91, "UP");

        open(CHANGING_PAGE);

        PlaywrightAssertions.assertThat(governanceExcerpt()).containsText("🟢 91 %");
        PlaywrightAssertions.assertThat(governanceExcerpt()).containsText("↑ up");
        assertNothingWentWrongInTheBrowser();
    }

    // ------------------------------------------------------------------------------------------------------
    // Both.
    // ------------------------------------------------------------------------------------------------------

    /**
     * A system neither import knows shows no excerpt at all - no frame, no message, not the placeholder - and the
     * page is as it was.
     */
    @Test
    void aSystemNeitherImportKnowsShowsNone() {
        List<Response> answers = Collections.synchronizedList(new ArrayList<>());
        page.onResponse(response -> {
            if (response.url().contains("/ui-api/excerpts/")) {
                answers.add(response);
            }
        });

        open(SYSTEM_WITHOUT_DATA_PAGE);
        page.waitForCondition(() -> answers.size() == 2);

        assertThat(answers).extracting(Response::status).containsOnly(204);
        assertThat(answers).extracting(Response::url).anyMatch(url ->
                url.endsWith("/ui-api/excerpts/deployments?component=" + OTHER_COMPONENT));
        assertThat(answers).extracting(Response::url).anyMatch(url ->
                url.endsWith("/ui-api/excerpts/governance/systems?system=" + OTHER_SYSTEM));
        PlaywrightAssertions.assertThat(page.locator("article h1").first()).hasText(OTHER_SYSTEM);
        PlaywrightAssertions.assertThat(page.locator("[data-jeap-excerpt]")).hasCount(0);
        PlaywrightAssertions.assertThat(page.locator("code.language-jeap-excerpts, pre.language-jeap-excerpts"))
                .hasCount(0);
        assertNothingWentWrongInTheBrowser();
    }

    // ------------------------------------------------------------------------------------------------------

    private Locator deploymentExcerpt() {
        return page.locator("[data-jeap-excerpt='deployments']");
    }

    private Locator governanceExcerpt() {
        return page.locator("[data-jeap-excerpt='governance']");
    }

    private String referenceTree() {
        return environments().stream().filter(environment -> environment.id().equals("ref")).findFirst()
                .orElseThrow().routePrefix();
    }

    private List<Request> requestsTo(String path) {
        List<Request> seen = Collections.synchronizedList(new ArrayList<>());
        page.onRequest(request -> {
            if (request.url().contains(path)) {
                seen.add(request);
            }
        });
        return seen;
    }

    /** As the excerpt prints a day: in the service's zone, which is this JVM's. */
    private static String shortDate(Instant time) {
        return DateTimeFormatter.ofPattern("dd.MM.").withZone(ZoneId.systemDefault()).format(time);
    }

    private static String dateTime(Instant time) {
        return DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.systemDefault()).format(time);
    }
}
