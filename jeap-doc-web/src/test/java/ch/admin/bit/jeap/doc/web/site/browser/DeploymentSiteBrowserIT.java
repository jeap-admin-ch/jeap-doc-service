package ch.admin.bit.jeap.doc.web.site.browser;

import ch.admin.bit.jeap.doc.domain.DisplayTime;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ColorScheme;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

import static ch.admin.bit.jeap.doc.web.site.browser.ImportedData.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * <b>The deployment site as the reader sees it</b>: the details page of a deployment, the colors of the current
 * state and the version-flow diagram of a component.
 * <p>
 * The deployment log is stored as its import stores it, the deployment site is really generated with Docusaurus
 * and published by the runner, and Chrome opens its pages. The details page reads the deployment live from the
 * running service, after it has hydrated, and links through the lookups only a publication stores. What the
 * site's pages contain is {@code DeploymentLogSiteBuilderIT}'s business, and the rules behind the colors, the
 * diagram and the details are node tests of the site template.
 * <p>
 * The site is generated once per JVM, see {@link ImportedData}; nothing of the architecture site
 * is opened here.
 */
class DeploymentSiteBrowserIT extends SiteBrowserTestBase {

    private static final String ROOT = "/site/" + DEPLOYMENT_SITE;
    private static final String DETAILS = ROOT + "/deployment/";
    private static final String OVERVIEW = ROOT + "/systems/orders/";
    private static final String COMPONENT_PAGE = ROOT + "/systems/orders/components/orders-api/";

    /** The column of PROD in the current state: the component, then DEV, REF and PROD. */
    private static final int PROD_COLUMN = 3;

    @Autowired
    private ApplicationContext application;

    private ImportedData imported;

    @Override
    protected void prepareWhatIsServed() {
        imported = new ImportedData(application);
        imported.prepareFor(getClass());
    }

    @AfterAll
    static void forgetTheImportedData(@Autowired ApplicationContext context) {
        ImportedData.forget(context);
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

    /**
     * What the page says where it has no deployment to show - none named, one not known, the service not
     * answering - and that this costs the page its details and nothing else: the sidebar still leads on.
     */
    @ParameterizedTest(name = "{1}")
    @CsvSource(delimiter = '|', textBlock = """
            ?id=browser-dl-never-stored | unknown     | 200 | This deployment is not known. A deployment recorded moments ago appears after the next import.
                                        | noId        | 200 | No deployment is named.
            ?id=browser-dl-orders-api-PROD-1 | unavailable | 503 | The details of this deployment could not be loaded. The rest of the site is not affected; try again later.
            """)
    void whenNoDeploymentCanBeShown_thenThePageSaysWhyAndTheRestOfTheSiteWorks(String query, String status,
                                                                             int answered, String said) {
        if (answered != 200) {
            page.route("**/ui-api/deployment-log/deployments**", route -> route.fulfill(
                    new Route.FulfillOptions().setStatus(answered)));
        }

        open(DETAILS + (query == null ? "" : query));

        PlaywrightAssertions.assertThat(details(status)).containsText(said);
        assertThat(pageErrors).isEmpty();
        page.locator("nav.menu a[href='" + ROOT + "/systems/']").click();
        page.waitForURL(url -> url.endsWith(ROOT + "/systems/"));
        PlaywrightAssertions.assertThat(page.locator("article h1").first()).isVisible();
    }

    /**
     * A reader goes from the shell to a system, a stage and a deployment's details and back. The shell, a system and
     * a Jira project are separate builds, so every step into another part loads a page rather than being routed by
     * a build that knows only its own part; the sidebar of a system or a Jira project shows its own pages and the
     * way back to the start page, the systems, the stages and the changes.
     * <p>
     * A stage's list is read live, without a token, and has the columns and the table controls of a generated
     * one; its links lead into the parts of the site as the generated list's did.
     */
    @Test
    void aReaderGoesFromTheShellToASystemAStageAndADeploymentAndBack() {
        List<String> stageRequests = new CopyOnWriteArrayList<>();
        page.onRequest(request -> {
            if (request.url().contains("/ui-api/deployment-log/stages")) {
                stageRequests.add(request.url() + " " + request.headers().containsKey("authorization"));
            }
        });
        open(ROOT + "/");
        Locator sidebar = page.locator("nav.menu");
        sidebar.locator("a[href='" + ROOT + "/systems/']").click();
        page.waitForURL(url -> url.endsWith(ROOT + "/systems/"));
        Locator toTheSystem = sidebar.locator("a[href='" + OVERVIEW + "']");
        PlaywrightAssertions.assertThat(toTheSystem).hasText("orders");

        markThisPageLoad();
        toTheSystem.click();
        page.waitForURL(url -> url.endsWith(OVERVIEW));
        PlaywrightAssertions.assertThat(page.locator("article h1").first()).containsText("orders");
        assertThisIsANewPageLoad();
        PlaywrightAssertions.assertThat(sidebar.locator("a.menu__link").first()).hasAttribute("href", ROOT + "/");
        // The system's pages under Systems, before Stages and Changes.
        assertThat(sidebarLabels()).containsExactly("Start page", "Systems", "orders", "History", "Components",
                "Stages", "Changes");
        PlaywrightAssertions.assertThat(sidebar.locator("a[href='" + COMPONENT_PAGE + "']")).hasCount(0);
        sidebar.locator("a.menu__link", new Locator.LocatorOptions().setHasText("Components")).click();
        PlaywrightAssertions.assertThat(sidebar.locator("a[href='" + COMPONENT_PAGE + "']")).isVisible();

        markThisPageLoad();
        sidebar.locator("a[href='" + ROOT + "/stages/']").click();
        page.waitForURL(url -> url.endsWith(ROOT + "/stages/"));
        assertThisIsANewPageLoad();
        page.locator("article a[href='" + ROOT + "/stages/prod/']").click();
        page.waitForURL(url -> url.endsWith(ROOT + "/stages/prod/"));
        PlaywrightAssertions.assertThat(page.locator("article h1").first()).hasText("Deployments on PROD");
        Locator stage = page.locator("[data-jeap-deployment-stage='loaded']");
        PlaywrightAssertions.assertThat(stage.locator("thead th")).hasText(new String[]{
                "Started", "System", "Component", "Version", "Types", "State", "Duration", "Started by"});
        Locator deployed = stage.locator("tbody tr", new Locator.LocatorOptions().setHasText("2.4.0"));
        PlaywrightAssertions.assertThat(deployed.locator("td")).hasText(new String[]{
                DisplayTime.of(STARTED_AT), "orders", "orders-api", "2.4.0", "CODE", "SUCCESS", "3 min 5 s",
                "pipeline"});
        assertThat(deployed.locator("td").nth(1).locator("a").getAttribute("href")).isEqualTo(OVERVIEW);
        assertThat(deployed.locator("td").nth(2).locator("a").getAttribute("href")).isEqualTo(COMPONENT_PAGE);
        // Sortable as a generated table is: the controls move the rows of a list React rendered once, and the
        // console stays empty - which the end of this test asserts.
        Locator started = stage.locator("tbody tr td:first-child");
        List<String> newestFirst = started.allTextContents();
        assertThat(newestFirst).hasSizeGreaterThan(1);
        stage.locator("thead th button[aria-label='Sort by Started']").click();
        PlaywrightAssertions.assertThat(stage.locator("thead th").first()).hasAttribute("aria-sort", "ascending");
        assertThat(started.allTextContents()).containsExactlyElementsOf(newestFirst.reversed());
        PlaywrightAssertions.assertThat(stage).hasAttribute("data-pagefind-ignore", "all");
        assertThat(stageRequests).containsExactly(
                page.url().substring(0, page.url().indexOf(ROOT)) + "/ui-api/deployment-log/stages?environment=PROD"
                + " false");

        // Within the shell the router changes the page, so React unmounts a list the controls have changed: to DEV,
        // whose list is long enough for the filter, and back, without a page load either way.
        markThisPageLoad();
        page.locator("nav.menu a.menu__link[href='" + ROOT + "/stages/dev/']").click();
        page.waitForURL(url -> url.endsWith(ROOT + "/stages/dev/"));
        Locator dev = page.locator("[data-jeap-deployment-stage='loaded']");
        PlaywrightAssertions.assertThat(dev.locator("tbody tr")).not().hasCount(0);
        dev.locator("input.jeapTableFilterInput").fill("batch-job-03");
        PlaywrightAssertions.assertThat(dev.locator("tbody tr:visible")).hasCount(1);
        PlaywrightAssertions.assertThat(dev.locator("tbody tr:visible mark").first()).isVisible();
        PlaywrightAssertions.assertThat(dev.locator("tbody tr:visible td").nth(2)).hasText("batch-job-03");
        page.goBack();
        page.waitForURL(url -> url.endsWith(ROOT + "/stages/prod/"));
        PlaywrightAssertions.assertThat(page.locator("[data-jeap-deployment-stage='loaded'] tbody tr"))
                .hasCount(newestFirst.size());
        assertThat(page.evaluate("() => window.jeapJourneyMark === true"))
                .describedAs("the router, not a page load, between the stages").isEqualTo(true);

        page.locator("article a[href='" + DETAILS + "?id=" + EXTERNAL_ID + "']").click();
        page.waitForURL(url -> url.contains("/deployment/?id=" + EXTERNAL_ID));
        PlaywrightAssertions.assertThat(details("loaded").locator("h1")).containsText("orders-api (PROD)");

        // And back the way the reader came, into the system's part again.
        page.goBack();
        page.waitForURL(url -> url.endsWith(ROOT + "/stages/prod/"));
        page.goBack();
        page.goBack();
        page.waitForURL(url -> url.endsWith(OVERVIEW));
        PlaywrightAssertions.assertThat(page.locator("article h1").first()).containsText("orders");

        // Out of it to the start page, and from there into a Jira project's part.
        markThisPageLoad();
        sidebar.locator("a.menu__link", new Locator.LocatorOptions().setHasText("Start page")).click();
        page.waitForURL(url -> url.endsWith(ROOT + "/"));
        assertThisIsANewPageLoad();
        PlaywrightAssertions.assertThat(page.locator("article h1").first()).hasText("Deployments");
        sidebar.locator("a[href='" + ROOT + "/changes/']").click();
        page.waitForURL(url -> url.endsWith(ROOT + "/changes/"));
        markThisPageLoad();
        sidebar.locator("a[href='" + ROOT + "/changes/ord/']").click();
        page.waitForURL(url -> url.endsWith(ROOT + "/changes/ord/"));
        assertThisIsANewPageLoad();
        PlaywrightAssertions.assertThat(page.locator("article h1").first()).hasText("ORD");
        PlaywrightAssertions.assertThat(sidebar.locator("a.menu__link").nth(1))
                .hasAttribute("href", ROOT + "/systems/");
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * A cell of the current state has the color of its drift, in the light and the dark scheme, and its meaning
     * is read out rather than shown. Which cell gets which tone, and the legend, are written by the generator.
     */
    @Test
    void theCurrentStateIsColoredByItsDrift() {
        page.emulateMedia(new Page.EmulateMediaOptions().setColorScheme(ColorScheme.LIGHT));
        open(OVERVIEW);

        Locator prod = currentStateCell("orders-api", PROD_COLUMN);
        assertThat(backgroundOf(prod)).isEqualTo("rgb(227, 252, 239)");
        assertThat(((Number) prod.locator(".cellTone__meaning")
                .evaluate("element => element.getBoundingClientRect().width")).doubleValue())
                .describedAs("read out, not shown").isLessThanOrEqualTo(1);
        assertThat(backgroundOf(currentStateCell("orders-worker-01", PROD_COLUMN))).isEqualTo("rgb(222, 235, 255)");
        Locator legend = page.locator("article table").filter(new Locator.FilterOptions().setHasText("Meaning"));
        assertThat(backgroundOf(legend.locator("td").nth(1))).isEqualTo("rgb(255, 250, 230)");

        page.emulateMedia(new Page.EmulateMediaOptions().setColorScheme(ColorScheme.DARK));
        page.reload();
        assertThat(backgroundOf(currentStateCell("orders-api", PROD_COLUMN))).isEqualTo("rgb(28, 59, 46)");
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * The details page is no entry of the sidebar, and which deployment it shows only its address says. Once the
     * deployment has loaded, the sidebar marks where it belongs: its system, under the opened Systems category.
     * Before, everything stayed closed.
     */
    @Test
    void aDeploymentsDetailsMarkItsSystemInTheSidebar() {
        open(DETAILS + "?id=" + EXTERNAL_ID);
        details("loaded");

        Locator sidebar = page.locator("nav.menu");
        Locator system = sidebar.locator("a.menu__link[href='" + OVERVIEW + "']");
        PlaywrightAssertions.assertThat(system).isVisible();
        PlaywrightAssertions.assertThat(system).hasClass(java.util.regex.Pattern.compile("menu__link--active"));
        // The system and, as the theme does for any page in a category, the Systems category above it; no stage.
        PlaywrightAssertions.assertThat(sidebar.locator("a.menu__link--active"))
                .hasText(new String[]{"Systems", "orders"});

        // Away from the details, within the shell and without a page load, the mark goes with them.
        markThisPageLoad();
        sidebar.locator("a.menu__link[href='" + ROOT + "/stages/']").first().click();
        page.waitForURL(url -> url.endsWith(ROOT + "/stages/"));
        PlaywrightAssertions.assertThat(page.locator("article h1").first()).hasText("Stages");
        assertThat(page.evaluate("() => window.jeapJourneyMark === true")).describedAs("no page load").isEqualTo(true);
        PlaywrightAssertions.assertThat(system).not().hasClass(java.util.regex.Pattern.compile("menu__link--active"));
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * The pages are tables: no table of contents takes the right-hand side, and the content takes the whole width
     * beside the sidebar instead of the theme's reading width, so the current state's columns wrap as little as
     * the window allows.
     */
    @Test
    void aPageHasNoTableOfContentsAndTakesTheWholeWidthBesideTheSidebar() {
        page.setViewportSize(2000, 900);
        open(OVERVIEW);

        PlaywrightAssertions.assertThat(page.locator(".table-of-contents")).hasCount(0);
        double main = widthOf(page.locator("main"));
        double content = widthOf(page.locator("main .container").first());
        assertThat(content).describedAs("the content, in a main column %s wide", main)
                .isGreaterThan(main - 100);
        assertThat(content).describedAs("wider than the theme's reading width").isGreaterThan(1320);

        // Hiding the sidebar to make room for the tables widens them: the theme then limits the container with a
        // rule of its own, which the site's must still beat.
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Collapse sidebar")).click();
        // Measured once the sidebar has finished collapsing: halfway, the main column is still narrow enough for a
        // capped container to pass.
        page.waitForFunction("width => document.querySelector('main').getBoundingClientRect().width > width"
                + " && document.querySelector('aside.theme-doc-sidebar-container').getAnimations().length === 0"
                + " && document.querySelector('main').getAnimations({subtree: true}).length === 0", main);
        double hiddenMain = widthOf(page.locator("main"));
        double hiddenContent = widthOf(page.locator("main .container").first());
        assertThat(hiddenContent).describedAs("the content, in a main column %s wide", hiddenMain)
                .isGreaterThan(hiddenMain - 100)
                .isGreaterThan(content);
        assertNothingWentWrongInTheBrowser();
    }

    private static double widthOf(Locator element) {
        return ((Number) element.evaluate("element => element.getBoundingClientRect().width")).doubleValue();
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
        PlaywrightAssertions.assertThat(firstRow.locator("td").nth(PROD_COLUMN))
                .hasClass(Pattern.compile("cellTone--info"));

        // The bar is above the box the table scrolls in.
        table.locator("xpath=parent::div[contains(@class, 'tableScroll')]/preceding-sibling::*[1]"
                      + "[contains(@class, 'jeapTableFilter')]").locator("input")
                .fill("2.4.0");
        PlaywrightAssertions.assertThat(table.locator("tbody tr:visible")).hasCount(1);
        PlaywrightAssertions.assertThat(table.locator("tbody tr:visible td").nth(PROD_COLUMN))
                .hasClass(Pattern.compile("cellTone--positive"));
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * A point of the component's version flow is a link: clicking it opens that deployment's details. What the
     * diagram draws is {@code DeploymentLogSiteBuilderIT}'s and {@code version-flow.test.mjs}'s business.
     */
    @Test
    void aPointOfTheVersionFlowOpensItsDeployment() {
        open(COMPONENT_PAGE);

        Locator diagram = page.locator("[data-jeap-version-flow] svg");
        PlaywrightAssertions.assertThat(diagram).isVisible();
        assertNothingWentWrongInTheBrowser();

        diagram.locator("g[data-version='2.4.0'] a").last().locator("circle").click();
        page.waitForURL(url -> url.contains("/deployment/?id=" + EXTERNAL_ID));
        PlaywrightAssertions.assertThat(details("loaded").locator("h1")).containsText("orders-api (PROD)");
    }

    // ------------------------------------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private List<String> sidebarLabels() {
        return (List<String>) page.locator("nav.menu a.menu__link")
                .evaluateAll("links => links.map(link => link.textContent.trim())");
    }

    /** Marks the page the browser has loaded, so that the next step can tell a new page load from routing. */
    private void markThisPageLoad() {
        page.evaluate("() => { window.jeapJourneyMark = true; }");
    }

    private void assertThisIsANewPageLoad() {
        assertThat(page.evaluate("() => window.jeapJourneyMark === true"))
                .describedAs("a step into another part loads a page, at %s", page.url()).isEqualTo(false);
    }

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
}
