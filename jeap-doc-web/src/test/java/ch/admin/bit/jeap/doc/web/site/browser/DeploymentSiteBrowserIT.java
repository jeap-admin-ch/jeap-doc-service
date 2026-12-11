package ch.admin.bit.jeap.doc.web.site.browser;

import ch.admin.bit.jeap.doc.domain.DisplayTime;
import ch.admin.bit.jeap.doc.domain.DocumentationBuildRunner;
import ch.admin.bit.jeap.doc.domain.DocumentationBuildTrigger;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.ColorScheme;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * <b>The deployment site as the reader sees it</b>: the details page of a deployment, the colors of the current
 * state and the version-flow diagram of a component.
 * <p>
 * The deployment log is stored as its import stores it, the deployment site is really generated with Docusaurus
 * and published, and Chrome opens its pages. The details page reads the deployment live from the running
 * service, after it has hydrated, and links into the pages the site was built with.
 * <p>
 * The site is this class's own and built once. What the class stores of the deployment log it removes again:
 * the web integration tests share the database.
 */
class DeploymentSiteBrowserIT extends BrowserTestBase {

    private static final String SITE = "deplogsite";
    private static final String ROOT = "/site/" + SITE;
    private static final String DETAILS = ROOT + "/deployment/";
    private static final String OVERVIEW = ROOT + "/systems/orders/";
    private static final String COMPONENT_PAGE = ROOT + "/systems/orders/components/orders-api/";

    /** Recent, so that the site lists the deployment and its component has a page to link to. */
    private static final Instant STARTED_AT = Instant.now().minus(Duration.ofHours(2)).truncatedTo(ChronoUnit.SECONDS);
    private static final LocalDate DAY = LocalDate.ofInstant(STARTED_AT, ZoneOffset.UTC);
    private static final String EXTERNAL_ID = "details-browser-orders-api-PROD-1";
    private static final String EARLIER_ID = "details-browser-orders-api-DEV-1";

    /** Enough components for the current state to get a filter, which a table of more than 15 rows gets. */
    private static final int MORE_COMPONENTS = 16;

    /** Upstream text, which the page shows as text. */
    private static final String MARKUP = "<b data-injected>not bold</b>";

    /** What the deployment pages in Confluence did not show, which the read API does not publish. */
    private static final String UNPUBLISHED = "unpublished-upstream-value";

    private static final int TICKS_UNTIL_BUILT = 20;

    @Autowired
    private DocumentationBuildRunner runner;

    @Autowired
    private DocumentationBuildTrigger trigger;

    @Autowired
    private DocumentationBuildRequestRepository requests;

    @Autowired
    private DeploymentLogResourceRepository resources;

    @Autowired
    private DeploymentLogDeploymentRepository deployments;

    private static boolean built;

    @DynamicPropertySource
    static void siteProperties(DynamicPropertyRegistry registry) {
        // Read from a Deployment Log Service nothing here calls: the deployment log is stored as its import
        // stores it, and the site generated from what was stored.
        registry.add("jeap.doc.sites." + SITE + ".title", () -> "Deployments");
        registry.add("jeap.doc.sites." + SITE + ".per-environment", () -> "false");
        registry.add("jeap.doc.sites." + SITE + ".content", () -> "deployment-log");
        registry.add("jeap.doc.sites." + SITE + ".publish-on-upload", () -> "false");
        registry.add("jeap.doc.deploymentlog.url", () -> "http://localhost:9/deploymentlog");
        registry.add("jeap.doc.deploymentlog.client-registration", () -> "deploymentlog");
        registry.add("jeap.doc.deploymentlog.import.cron", () -> "-");
        registry.add("jeap.doc.deploymentlog.import.full-cron", () -> "-");
        registry.add("spring.security.oauth2.client.registration.deploymentlog.client-id", () -> "jme-doc-service");
        registry.add("spring.security.oauth2.client.registration.deploymentlog.client-secret", () -> "secret");
        registry.add("spring.security.oauth2.client.registration.deploymentlog.authorization-grant-type",
                () -> "client_credentials");
        registry.add("spring.security.oauth2.client.registration.deploymentlog.provider", () -> "deploymentlog");
        registry.add("spring.security.oauth2.client.provider.deploymentlog.token-uri",
                () -> "http://localhost/auth/realms/test/protocol/openid-connect/token");
    }

    /** The site, generated once for the class. */
    @Override
    protected void prepareWhatIsServed() {
        if (built) {
            return;
        }
        storeTheDeploymentLog();
        trigger.requestBecauseTheDeploymentLogWasImported(null);
        buildWhatIsOwed();
        built = true;
    }

    @AfterAll
    static void forgetTheDeploymentLog(@Autowired JdbcTemplate jdbc) {
        jdbc.update("delete from deploymentlog_deployment where external_id = ?", EXTERNAL_ID);
        jdbc.update("delete from deploymentlog_link_lookup where site_id = ?", SITE);
        jdbc.update("delete from deploymentlog_day d where d.day = ? and not exists "
                    + "(select 1 from deploymentlog_deployment x where x.day = d.day)", Date.valueOf(DAY));
        jdbc.update("delete from deploymentlog_resource where kind in (?, ?, ?, ?, ?, ?)",
                DeploymentLogResourceKind.ENVIRONMENTS.name(), DeploymentLogResourceKind.SYSTEMS_INDEX.name(),
                DeploymentLogResourceKind.CURRENT_STATE.name(), DeploymentLogResourceKind.JIRA_PROJECTS_INDEX.name(),
                DeploymentLogResourceKind.JIRA_ISSUES.name(), DeploymentLogResourceKind.VERSION_FLOWS.name());
    }

    // ------------------------------------------------------------------------------------------------------
    // The scenarios.
    // ------------------------------------------------------------------------------------------------------

    /**
     * The fields of the deployment, read once and without a token, and the links of the answer resolved against
     * the site's base URL - each to a page the build wrote.
     */
    @Test
    void aKnownDeploymentShowsItsDetailsAndLinksIntoTheSite() {
        List<String> detailsRequests = new CopyOnWriteArrayList<>();
        page.onRequest(request -> {
            if (request.url().contains("/ui-api/deployment-log/deployments")) {
                detailsRequests.add(request.url() + " " + request.headers().containsKey("authorization"));
            }
        });

        open(DETAILS + "?id=" + EXTERNAL_ID);

        Locator details = details("loaded");
        PlaywrightAssertions.assertThat(details.locator("h1")).containsText("orders-api (PROD)");
        // What the deployment page in Confluence showed, in its order; the properties have a table of their own.
        PlaywrightAssertions.assertThat(details.locator("table").first().locator("th")).hasText(new String[]{
                "Kind", "System", "Component", "Deployment types", "Version", "Sequence", "Environment", "Platform",
                "State", "Message", "Started", "Ended", "Duration", "Started by", "Deployment unit", "ID",
                "Remedy change"});
        PlaywrightAssertions.assertThat(row("Environment")).hasText("PROD");
        PlaywrightAssertions.assertThat(row("Duration")).hasText("3 min 5 s");
        PlaywrightAssertions.assertThat(row("Started by")).hasText("pipeline");
        PlaywrightAssertions.assertThat(row("Deployment unit")).hasText("DOCKER_IMAGE orders-api:2.4.0");
        assertThat(row("Version").locator("a").getAttribute("href"))
                .isEqualTo("https://git.example.com/orders/commit/2.4.0");
        assertThat(row("Remedy change").locator("a").getAttribute("href"))
                .isEqualTo("https://changes.example.com/CHG-7");
        PlaywrightAssertions.assertThat(details.locator("h2")).hasText(new String[]{
                "Links", "Build jobs", "Properties", "Changes since version 2.3.1"});
        PlaywrightAssertions.assertThat(details.locator("tr", new Locator.LocatorOptions().setHasText("region")))
                .hasText("regionnorth");
        PlaywrightAssertions.assertThat(details).containsText("Two fixes");
        // Written from the Deployment Log Service, which the footer says, rather than from the architecture model.
        PlaywrightAssertions.assertThat(page.getByLabel("Where this page came from"))
                .containsText("from the Deployment Log Service");
        PlaywrightAssertions.assertThat(page.getByLabel("Where this page came from"))
                .not().containsText("architecture model");
        // Delivered in UTC, and shown in the zone the lists of the site are written in.
        PlaywrightAssertions.assertThat(row("Started")).hasText(DisplayTime.of(STARTED_AT));
        PlaywrightAssertions.assertThat(page).hasTitle(Pattern.compile("orders-api \\(PROD\\)"));

        assertThat(row("System").locator("a").getAttribute("href")).isEqualTo(ROOT + "/systems/orders/");
        assertThat(row("Component").locator("a").getAttribute("href"))
                .isEqualTo(ROOT + "/systems/orders/components/orders-api/");
        // The issue the changelog names, into Jira and to its view on the site.
        Locator issue = details.locator("li", new Locator.LocatorOptions().setHasText("ORD-12"));
        assertThat(issue.locator("a", new Locator.LocatorOptions().setHasText("ORD-12")).getAttribute("href"))
                .isEqualTo("https://jira.example.com/browse/ORD-12");
        assertThat(issue.locator("a", new Locator.LocatorOptions().setHasText("deployments")).getAttribute("href"))
                .isEqualTo(ROOT + "/changes/ord/ord-12/");

        assertThat(detailsRequests).containsExactly(url("/ui-api/deployment-log/deployments?externalId="
                                                        + EXTERNAL_ID) + " false");
        assertNothingWentWrongInTheBrowser();

        for (String link : List.of(ROOT + "/systems/orders/", ROOT + "/systems/orders/components/orders-api/",
                ROOT + "/changes/ord/ord-12/")) {
            Response served = open(link);
            assertThat(served.status()).describedAs(link).isEqualTo(200);
            PlaywrightAssertions.assertThat(page.getByText("Page Not Found")).hasCount(0);
        }

        // And following one from the page goes there, in the reader's tab.
        open(DETAILS + "?id=" + EXTERNAL_ID);
        row("Component").locator("a").click();
        page.waitForURL(url -> url.endsWith(ROOT + "/systems/orders/components/orders-api/"));
        PlaywrightAssertions.assertThat(page.locator("article h1").first()).containsText("orders-api");
        PlaywrightAssertions.assertThat(page.getByLabel("Where this page came from"))
                .containsText("from the Deployment Log Service");
    }

    /**
     * Upstream text is shown as text, never as markup, and what Confluence did not show - fields such as the
     * staging type or the references, and a field the Deployment Log Service adds later - is not shown at all.
     */
    @Test
    void upstreamTextIsShownAsTextAndWhatIsNotPublishedIsNotShown() {
        open(DETAILS + "?id=" + EXTERNAL_ID);

        Locator details = details("loaded");
        PlaywrightAssertions.assertThat(row("Message")).hasText(MARKUP);
        PlaywrightAssertions.assertThat(page.locator("[data-injected]")).hasCount(0);
        PlaywrightAssertions.assertThat(details).not().containsText(UNPUBLISHED);
        PlaywrightAssertions.assertThat(details).not().containsText("STAGED");
        assertNothingWentWrongInTheBrowser();
    }

    /** The page keeps the sidebar of the site, though it is not an entry of it. */
    @Test
    void theDetailsPageKeepsTheSidebar() {
        open(DETAILS + "?id=" + EXTERNAL_ID);

        details("loaded");
        Locator sidebar = page.locator("nav.menu");
        PlaywrightAssertions.assertThat(sidebar).isVisible();
        PlaywrightAssertions.assertThat(sidebar.locator("a[href='" + ROOT + "/systems/']")).hasCount(1);
        PlaywrightAssertions.assertThat(sidebar.locator("a[href^='" + DETAILS + "']")).hasCount(0);
    }

    @Test
    void anUnknownDeploymentSaysSo() {
        open(DETAILS + "?id=details-browser-never-stored");

        PlaywrightAssertions.assertThat(details("unknown")).containsText(
                "This deployment is not known. A deployment recorded moments ago appears after the next import.");
        assertThat(pageErrors).isEmpty();
    }

    @Test
    void anAddressNamingNoDeploymentSaysSo() {
        open(DETAILS);

        PlaywrightAssertions.assertThat(details("noId")).containsText("No deployment is named.");
        assertNothingWentWrongInTheBrowser();
    }

    /** The service failing to answer costs this page its details, and nothing else. */
    @Test
    void whenTheDetailsCannotBeRead_thenThePageSaysSoAndTheRestOfTheSiteWorks() {
        page.route("**/ui-api/deployment-log/deployments**", route -> route.fulfill(
                new Route.FulfillOptions().setStatus(503)));

        open(DETAILS + "?id=" + EXTERNAL_ID);

        PlaywrightAssertions.assertThat(details("unavailable")).containsText(
                "The details of this deployment could not be loaded. The rest of the site is not affected; "
                + "try again later.");
        assertThat(pageErrors).isEmpty();
        page.locator("nav.menu a[href='" + ROOT + "/systems/']").click();
        page.waitForURL(url -> url.endsWith(ROOT + "/systems/"));
        PlaywrightAssertions.assertThat(page.locator("article h1").first()).isVisible();
    }

    /**
     * A cell of the current state has the color of its drift, in the light and the dark scheme, and its meaning
     * for a screen reader; a development cell is not compared. The legend below says what the colors mean.
     */
    @Test
    void theCurrentStateIsColoredByItsDriftAndTheLegendExplainsTheColors() {
        page.emulateMedia(new Page.EmulateMediaOptions().setColorScheme(ColorScheme.LIGHT));
        open(OVERVIEW);

        Locator prod = currentStateCell("orders-api", 2);
        PlaywrightAssertions.assertThat(prod).hasClass(Pattern.compile("cellTone--positive"));
        assertThat(backgroundOf(prod)).isEqualTo("rgb(227, 252, 239)");
        PlaywrightAssertions.assertThat(prod.locator(".cellTone__meaning"))
                .hasText(" (Same version on all non-development stages)");
        assertThat(((Number) prod.locator(".cellTone__meaning")
                .evaluate("element => element.getBoundingClientRect().width")).doubleValue())
                .describedAs("read out, not shown").isLessThanOrEqualTo(1);
        Locator dev = currentStateCell("orders-api", 1);
        PlaywrightAssertions.assertThat(dev).not().hasClass(Pattern.compile("cellTone"));
        assertThat(backgroundOf(currentStateCell("orders-worker-01", 2))).isEqualTo("rgb(222, 235, 255)");

        Locator legend = page.locator("article table").filter(new Locator.FilterOptions().setHasText("Meaning"));
        PlaywrightAssertions.assertThat(legend.locator("td")).hasText(new String[]{
                "Same version on all non-development stages", "Higher version than on the next stage",
                "Missing on the next stage"});
        assertThat(backgroundOf(legend.locator("td").nth(1))).isEqualTo("rgb(255, 250, 230)");
        PlaywrightAssertions.assertThat(page.locator("article")).containsText(
                "Legend - development environments are not compared.");
        PlaywrightAssertions.assertThat(page.locator("article")).not().containsText(":cell-tone");

        page.emulateMedia(new Page.EmulateMediaOptions().setColorScheme(ColorScheme.DARK));
        page.reload();
        assertThat(backgroundOf(currentStateCell("orders-api", 2))).isEqualTo("rgb(28, 59, 46)");
        assertNothingWentWrongInTheBrowser();
    }

    /** Sorting and filtering move toned cells as they are: the color stays with its cell. */
    @Test
    void aTonedTableIsSortedAndFilteredByItsText() {
        open(OVERVIEW);
        Locator table = page.locator("article table").first();

        table.locator("th", new Locator.LocatorOptions().setHasText("Component")).locator("button").click();
        table.locator("th", new Locator.LocatorOptions().setHasText("Component")).locator("button").click();
        Locator firstRow = table.locator("tbody tr").first();
        PlaywrightAssertions.assertThat(firstRow.locator("td").first()).hasText("orders-worker-16");
        PlaywrightAssertions.assertThat(firstRow.locator("td").nth(2)).hasClass(Pattern.compile("cellTone--info"));

        table.locator("xpath=preceding-sibling::*[1][contains(@class, 'jeapTableFilter')]").locator("input")
                .fill("2.4.0");
        PlaywrightAssertions.assertThat(table.locator("tbody tr:visible")).hasCount(1);
        PlaywrightAssertions.assertThat(table.locator("tbody tr:visible td").nth(2))
                .hasClass(Pattern.compile("cellTone--positive"));
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * The component page draws what it lists: one line per version, one point per deployment, each linking to
     * the deployment's details.
     */
    @Test
    void theComponentPageDrawsTheVersionFlowOfWhatItLists() {
        open(COMPONENT_PAGE);

        Locator diagram = page.locator("[data-jeap-version-flow] svg");
        PlaywrightAssertions.assertThat(diagram).isVisible();
        PlaywrightAssertions.assertThat(diagram.locator("g[data-version]")).hasCount(2);
        PlaywrightAssertions.assertThat(diagram.locator("g[data-version='2.4.0'] polyline")).hasCount(1);
        PlaywrightAssertions.assertThat(diagram.locator("g[data-version='2.3.1'] polyline")).hasCount(0);
        PlaywrightAssertions.assertThat(diagram.locator("circle")).hasCount(3);
        PlaywrightAssertions.assertThat(diagram.locator("text", new Locator.LocatorOptions().setHasText("PROD")))
                .hasCount(1);
        assertThat(diagram.locator("g[data-version='2.4.0'] a").first().getAttribute("href"))
                .isEqualTo(DETAILS + "?id=" + EARLIER_ID);
        assertThat(diagram.locator("g[data-version='2.3.1'] title").textContent()).endsWith("| FAILURE");
        assertNothingWentWrongInTheBrowser();

        diagram.locator("g[data-version='2.4.0'] a").last().locator("circle").click();
        page.waitForURL(url -> url.contains("/deployment/?id=" + EXTERNAL_ID));
        PlaywrightAssertions.assertThat(details("loaded").locator("h1")).containsText("orders-api (PROD)");
    }

    // ------------------------------------------------------------------------------------------------------

    private Locator currentStateCell(String component, int column) {
        return page.locator("article table").first().locator("tbody tr")
                .filter(new Locator.FilterOptions().setHas(page.locator("td:first-child",
                        new Page.LocatorOptions().setHasText(Pattern.compile("^" + component + "$")))))
                .locator("td").nth(column);
    }

    private static String backgroundOf(Locator cell) {
        return (String) cell.evaluate("element => getComputedStyle(element).backgroundColor");
    }

    private Locator details(String status) {
        Locator details = page.locator("[data-jeap-deployment-details='" + status + "']");
        PlaywrightAssertions.assertThat(details).isVisible();
        return details;
    }

    private Locator row(String label) {
        return page.locator("[data-jeap-deployment-details] tr").filter(new Locator.FilterOptions()
                .setHas(page.locator("th", new Page.LocatorOptions().setHasText(label)))).first().locator("td");
    }

    private void storeTheDeploymentLog() {
        store(DeploymentLogResourceKind.ENVIRONMENTS, null, """
                {"environments": [{"name": "DEV", "stagingOrder": 1, "development": true},
                                  {"name": "PROD", "stagingOrder": 2, "productive": true}],
                 "versionFlowStart": "DEV", "versionFlowEnd": "PROD"}""");
        StringBuilder more = new StringBuilder();
        StringBuilder moreState = new StringBuilder();
        for (int index = 1; index <= MORE_COMPONENTS; index++) {
            more.append(", {\"name\": \"orders-worker-%02d\", \"active\": true}".formatted(index));
            moreState.append("""
                    , {"name": "orders-worker-%02d", "active": true, "environments": [
                       {"environment": "PROD", "version": "1.%d.0", "drift": "MISSING_NEXT_STAGE"}]}"""
                    .formatted(index, index));
        }
        store(DeploymentLogResourceKind.SYSTEMS_INDEX, null, """
                {"systems": [{"name": "orders", "group": "Sales",
                              "components": [{"name": "orders-api", "active": true}%s]}]}""".formatted(more));
        // The development cell is marked too, and is not compared all the same.
        store(DeploymentLogResourceKind.CURRENT_STATE, "orders", """
                {"system": "orders", "components": [{"name": "orders-api", "active": true, "environments": [
                   {"environment": "DEV", "version": "2.5.0", "deployedAt": "%s",
                    "externalId": "%s", "drift": "LOWER_NEXT_STAGE"},
                   {"environment": "PROD", "version": "2.4.0", "deployedAt": "%s",
                    "externalId": "%s", "drift": "CONSISTENT"}]}%s]}"""
                .formatted(STARTED_AT.minusSeconds(3600), EARLIER_ID, STARTED_AT, EXTERNAL_ID, moreState));
        // Two versions: one with a line through two deployments, one with a single point.
        store(DeploymentLogResourceKind.VERSION_FLOWS, "orders", """
                {"system": "orders", "components": [{"name": "orders-api", "versions": [
                   {"name": "2.4.0", "latestDeploymentAt": "%s", "jiraIssues": [], "deployments": [
                      {"externalId": "%s", "environment": "PROD", "startedAt": "%s", "state": "SUCCESS",
                       "stagingType": "STAGED", "finalDeploymentEnvironments": []},
                      {"externalId": "%s", "environment": "DEV", "startedAt": "%s", "state": "SUCCESS",
                       "stagingType": "STAGED", "finalDeploymentEnvironments": ["PROD"]}]},
                   {"name": "2.3.1", "latestDeploymentAt": "%s", "jiraIssues": [], "deployments": [
                      {"externalId": "%s", "environment": "DEV", "startedAt": "%s", "state": "FAILURE",
                       "stagingType": "STAGED", "finalDeploymentEnvironments": []}]}]}]}"""
                .formatted(STARTED_AT, EXTERNAL_ID, STARTED_AT, EARLIER_ID, STARTED_AT.minusSeconds(3600),
                        STARTED_AT.minusSeconds(7200), "details-browser-orders-api-DEV-0",
                        STARTED_AT.minusSeconds(7200)));
        store(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, null, """
                {"projects": [{"key": "ORD"}]}""");
        store(DeploymentLogResourceKind.JIRA_ISSUES, "ORD", """
                {"project": "ORD", "issues": [
                   {"key": "ORD-12", "url": "https://jira.example.com/browse/ORD-12",
                    "status": {"reached": "PROD"},
                    "latestDeployment": {"externalId": "%s", "startedAt": "%s"},
                    "deployments": ["%s"]}]}""".formatted(EXTERNAL_ID, STARTED_AT, EXTERNAL_ID));

        String deployment = """
                {"externalId": "%s", "kind": "DEPLOYMENT", "state": "SUCCESS", "message": %s,
                 "startedAt": "%s", "endedAt": "%s", "startedBy": "pipeline",
                 "system": "orders", "component": "orders-api", "environment": "PROD",
                 "sequence": "NEW", "deploymentTypes": ["CODE"],
                 "stagingType": "STAGED", "finalDeploymentEnvironments": ["%s"], "references": ["%s"],
                 "version": {"name": "2.4.0", "committedAt": "%s",
                             "versionControlUrl": "https://git.example.com/orders/commit/2.4.0",
                             "deploymentUnit": {"type": "DOCKER_IMAGE", "coordinates": "orders-api:2.4.0",
                                                "artifactRepositoryUrl": "https://registry.example.com/orders-api"}},
                 "target": {"type": "AWS", "url": "https://console.example.com", "details": "cluster: orders"},
                 "remedyChange": {"id": "CHG-7", "url": "https://changes.example.com/CHG-7"},
                 "links": [{"label": "Pipeline run", "url": "https://ci.example.com/run/7"}],
                 "buildJobLinks": [{"label": "Build", "url": "https://ci.example.com/build/42"}],
                 "properties": {"region": "north"},
                 "changelog": {"comment": "Two fixes", "comparedToVersion": "2.3.1",
                               "jiraIssues": [{"key": "ORD-12", "url": "https://jira.example.com/browse/ORD-12"}]},
                 "addedLater": "%s"}
                """.formatted(EXTERNAL_ID, "\"" + MARKUP.replace("\"", "\\\"") + "\"", STARTED_AT,
                STARTED_AT.plusSeconds(185), UNPUBLISHED, UNPUBLISHED, UNPUBLISHED, UNPUBLISHED);
        deployments.store(new DeploymentLogDeployment(EXTERNAL_ID, DAY, "sha256:details-browser", "orders",
                "orders-api", "PROD", STARTED_AT, deployment.getBytes(StandardCharsets.UTF_8)), Instant.now());
    }

    private void store(DeploymentLogResourceKind kind, String key, String json) {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        resources.store(List.of(new DeploymentLogResource(kind, key, "\"" + kind + "-" + json.hashCode() + "\"",
                bytes, bytes.length, Instant.now())));
    }

    private void buildWhatIsOwed() {
        for (int tick = 0; tick < TICKS_UNTIL_BUILT; tick++) {
            if (owed().isEmpty()) {
                return;
            }
            runner.runOnce();
        }
        throw new AssertionError("Still owed a build after %d ticks: %s".formatted(TICKS_UNTIL_BUILT, owed()));
    }

    private List<String> owed() {
        return requests.pending().stream()
                .filter(request -> request.site().equals(SITE))
                .map(request -> request.site() + "/" + request.part().part())
                .toList();
    }
}
