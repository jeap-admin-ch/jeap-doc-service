package ch.admin.bit.jeap.doc.web.site.browser;

import ch.admin.bit.jeap.doc.domain.DocumentationBuildRunner;
import ch.admin.bit.jeap.doc.domain.DocumentationBuildTrigger;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportJob;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository;
import ch.admin.bit.jeap.doc.domain.port.PublishedPart;
import ch.admin.bit.jeap.security.test.client.configuration.JeapOAuth2IntegrationTestClientConfiguration;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.ColorScheme;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * <b>The deployment excerpt, all the way to what the reader sees.</b>
 * <p>
 * The architecture repository answers over HTTP and the import stores its landscape; the deployment log is stored
 * as the deployment-log import stores it; both sites are really generated with Docusaurus and published; and
 * Chrome opens the architecture pages, which read the excerpt from the running service and link into the
 * deployment site that was generated beside them. Nothing between the stored data and the pixels is stubbed.
 * <p>
 * Ordered, because the sites are built once - a build is most of a minute - and the case that stores a new
 * deployment comes after the ones that read the data. What the class stores it removes again.
 */
@Import(JeapOAuth2IntegrationTestClientConfiguration.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DeploymentExcerptBrowserIT extends BrowserTestBase {

    /** The architecture site, below {@code /site/}, with two environment trees that match the deployment log's. */
    private static final String SITE = "deparch";
    private static final String MAIN = "prod";
    private static final String OTHER = "ref";
    private static final String ROOT = "/site/" + SITE;

    /** The deployment site the excerpt links into. */
    private static final String DEPLOYMENT_SITE = "depsite";
    private static final String DEPLOYMENT_ROOT = "/site/" + DEPLOYMENT_SITE;

    private static final String SYSTEM_PAGE = ROOT + "/systems/orders/";
    private static final String COMPONENT_PAGE = ROOT
            + "/systems/orders/system-architecture/building-block-view/components/orders-api/";
    private static final String EXCERPT_REQUEST = "/ui-api/excerpts/deployments?component=orders-api"
                                                  + "&component=orders-web";

    /** Built on 18.11., so the excerpt shortens it. */
    private static final String BUILT_VERSION = "1.3.0-20261118090000";

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private static final Instant ON_PROD = NOW.minus(10, ChronoUnit.DAYS);
    private static final Instant ON_REF = NOW.minus(2, ChronoUnit.DAYS);
    private static final Instant FAILED = NOW.minus(1, ChronoUnit.DAYS);
    private static final Instant RUNNING = NOW.minus(1, ChronoUnit.HOURS);
    private static final Instant WEB_ON_PROD = NOW.minus(5, ChronoUnit.DAYS);

    private static final String PREFIX = "excerpt-browser-";
    private static final int TICKS_UNTIL_BUILT = 20;
    private static final Path SCREENSHOTS = Path.of("target/deployment-excerpt-screenshots");

    private static final WireMockServer ARCH_REPO = new WireMockServer(options().dynamicPort());

    @Autowired
    private ArchitectureImportJob importJob;

    @Autowired
    private DocumentationBuildRunner runner;

    @Autowired
    private DocumentationBuildTrigger trigger;

    @Autowired
    private DocumentationBuildRepository builds;

    @Autowired
    private DocumentationBuildRequestRepository requests;

    @Autowired
    private DeploymentLogResourceRepository resources;

    @Autowired
    private DeploymentLogDeploymentRepository deployments;

    private static boolean built;

    @BeforeAll
    static void startArchRepo() {
        ARCH_REPO.start();
        stub("/docs-api/systems", """
                {"systems": [{"name": "orders", "description": "Takes orders"},
                             {"name": "tariffs", "description": "Knows what things cost"}]}""");
        stub("/docs-api/systems/orders", """
                {"name": "orders", "description": "Takes orders",
                 "components": [{"name": "orders-api", "type": "BACKEND_SERVICE"},
                                {"name": "orders-web", "type": "FRONTEND"}],
                 "relations": []}""");
        stub("/docs-api/systems/tariffs", """
                {"name": "tariffs", "description": "Knows what things cost",
                 "components": [{"name": "tariffs-table", "type": "BACKEND_SERVICE"}],
                 "relations": []}""");
        stub("/docs-api/openapi-specs", "{\"artifacts\": []}");
        stub("/docs-api/database-schemas", "{\"artifacts\": []}");
        stub("/docs-api/systems/orders/messages", "{\"messages\": []}");
        stub("/docs-api/systems/tariffs/messages", "{\"messages\": []}");
    }

    @AfterAll
    static void stopArchRepo() {
        ARCH_REPO.stop();
    }

    @DynamicPropertySource
    static void siteProperties(DynamicPropertyRegistry registry) {
        for (String environment : List.of(MAIN, OTHER)) {
            registry.add("jeap.doc.archrepo.environments." + environment + ".url", ARCH_REPO::baseUrl);
            registry.add("jeap.doc.archrepo.environments." + environment + ".client-registration",
                    () -> "archrepo");
        }
        registry.add("spring.security.oauth2.client.registration.archrepo.client-id", () -> "jme-doc-service");
        registry.add("spring.security.oauth2.client.registration.archrepo.client-secret", () -> "secret");
        registry.add("spring.security.oauth2.client.registration.archrepo.authorization-grant-type",
                () -> "client_credentials");
        registry.add("spring.security.oauth2.client.registration.archrepo.provider", () -> "archrepo");
        registry.add("spring.security.oauth2.client.provider.archrepo.token-uri",
                () -> "http://localhost/auth/realms/test/protocol/openid-connect/token");

        registry.add("jeap.doc.sites." + SITE + ".title", () -> "Architecture");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].id", () -> MAIN);
        registry.add("jeap.doc.sites." + SITE + ".environments[0].short-name", () -> "PROD");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].label", () -> "Production");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].order", () -> "2");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].main", () -> "true");
        registry.add("jeap.doc.sites." + SITE + ".environments[1].id", () -> OTHER);
        registry.add("jeap.doc.sites." + SITE + ".environments[1].short-name", () -> "REF");
        registry.add("jeap.doc.sites." + SITE + ".environments[1].label", () -> "Reference");
        registry.add("jeap.doc.sites." + SITE + ".environments[1].order", () -> "1");
        registry.add("jeap.doc.sites." + SITE + ".environments[1].latest", () -> "true");

        // The deployment site: read from a Deployment Log Service nothing here calls - the deployment log is
        // stored as its import stores it - and generated from what was stored.
        registry.add("jeap.doc.sites." + DEPLOYMENT_SITE + ".title", () -> "Deployments");
        registry.add("jeap.doc.sites." + DEPLOYMENT_SITE + ".per-environment", () -> "false");
        registry.add("jeap.doc.sites." + DEPLOYMENT_SITE + ".content", () -> "deployment-log");
        registry.add("jeap.doc.sites." + DEPLOYMENT_SITE + ".publish-on-upload", () -> "false");
        registry.add("jeap.doc.deploymentlog.url", () -> ARCH_REPO.baseUrl() + "/deploymentlog");
        registry.add("jeap.doc.deploymentlog.client-registration", () -> "archrepo");
        registry.add("jeap.doc.deploymentlog.import.cron", () -> "-");
        registry.add("jeap.doc.deploymentlog.import.full-cron", () -> "-");
    }

    private static void stub(String path, String body) {
        ARCH_REPO.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo(path))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json").withBody(body)));
    }

    /** Both sites, generated once for the class. */
    @Override
    protected void prepareWhatIsServed() {
        if (built) {
            return;
        }
        storeTheDeploymentLog();
        importJob.importEnvironment(MAIN);
        importJob.importEnvironment(OTHER);
        trigger.requestEveryPart(SITE);
        trigger.requestEveryPart(DEPLOYMENT_SITE);
        buildWhatIsOwed();
        built = true;
    }

    @AfterAll
    static void forgetTheDeploymentLog(@Autowired JdbcTemplate jdbc) {
        jdbc.update("delete from deploymentlog_deployment where external_id like ?", PREFIX + "%");
        jdbc.update("delete from deploymentlog_day d where not exists "
                    + "(select 1 from deploymentlog_deployment x where x.day = d.day)");
        jdbc.update("delete from deploymentlog_link_lookup where site_id = ?", DEPLOYMENT_SITE);
        jdbc.update("delete from deploymentlog_resource where kind in (?, ?, ?, ?)",
                DeploymentLogResourceKind.ENVIRONMENTS.name(), DeploymentLogResourceKind.SYSTEMS_INDEX.name(),
                DeploymentLogResourceKind.CURRENT_STATE.name(), DeploymentLogResourceKind.VERSION_FLOWS.name());
    }

    // ------------------------------------------------------------------------------------------------------
    // The scenarios.
    // ------------------------------------------------------------------------------------------------------

    /**
     * The system page: a column per environment of the site in its order, the page's own marked, a row per
     * component with its current versions - shortened where they carry a build time, marked where they differ
     * from production - and the system's last deployment. Read once, for all components, without a token.
     */
    @Test
    @Order(1)
    void theSystemPageShowsTheCurrentVersionPerEnvironment() {
        List<Request> excerptRequests = excerptRequests();

        open(SYSTEM_PAGE);

        Locator excerpt = deploymentExcerpt();
        PlaywrightAssertions.assertThat(excerpt).isVisible();
        PlaywrightAssertions.assertThat(excerpt.locator("header"))
                .containsText("live · from the deployments site · current version per environment");
        PlaywrightAssertions.assertThat(excerpt.locator("thead th"))
                .hasText(new String[]{"Component", "Reference", "Production (current environment)"});

        Locator rows = excerpt.locator("tbody tr");
        PlaywrightAssertions.assertThat(rows).hasCount(2);
        Locator api = rows.nth(0).locator("td");
        PlaywrightAssertions.assertThat(api.nth(0)).hasText("orders-api");
        PlaywrightAssertions.assertThat(api.nth(1)).containsText("1.3.0");
        PlaywrightAssertions.assertThat(api.nth(1)).containsText("≠ prod");
        PlaywrightAssertions.assertThat(api.nth(1))
                .containsText("build 18.11. · deployed " + shortDate(ON_REF));
        PlaywrightAssertions.assertThat(api.nth(1).locator("[title='" + BUILT_VERSION + "']")).hasCount(1);
        PlaywrightAssertions.assertThat(api.nth(2)).containsText("1.2.0");
        PlaywrightAssertions.assertThat(api.nth(2)).not().containsText("≠");
        PlaywrightAssertions.assertThat(api.nth(2)).containsText("deployed " + shortDate(ON_PROD));
        Locator web = rows.nth(1).locator("td");
        PlaywrightAssertions.assertThat(web.nth(0)).hasText("orders-web");
        PlaywrightAssertions.assertThat(web.nth(1)).hasText("–");
        PlaywrightAssertions.assertThat(web.nth(2)).containsText("2.0.0");

        PlaywrightAssertions.assertThat(excerpt).containsText("Last deployment: orders-api " + BUILT_VERSION
                                                              + " on Production · " + dateTime(RUNNING)
                                                              + " · ⏳ running");
        // The components belong to two systems of the deployment log, and each is linked.
        PlaywrightAssertions.assertThat(excerpt.locator("footer")).containsText("orders on the deployments site →");
        PlaywrightAssertions.assertThat(excerpt.locator("footer"))
                .containsText("ops-orders on the deployments site →");

        assertThat(excerptRequests).hasSize(1);
        assertThat(excerptRequests.getFirst().url()).endsWith(EXCERPT_REQUEST);
        assertThat(excerptRequests.getFirst().headers()).doesNotContainKey("authorization");
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * The component page: the current version per environment with its deployment, and the latest deployments in
     * every state, the newest first.
     */
    @Test
    @Order(2)
    void theComponentPageShowsItsVersionsAndLatestDeployments() {
        open(COMPONENT_PAGE);

        Locator excerpt = deploymentExcerpt();
        PlaywrightAssertions.assertThat(excerpt.locator("header")).containsText("live · from the deployments site");
        Locator tables = excerpt.locator("table");
        PlaywrightAssertions.assertThat(tables).hasCount(2);
        PlaywrightAssertions.assertThat(tables.nth(0).locator("thead th"))
                .hasText(new String[]{"Environment", "Current version", "Deployed", "State"});
        Locator current = tables.nth(0).locator("tbody tr");
        PlaywrightAssertions.assertThat(current).hasCount(2);
        PlaywrightAssertions.assertThat(current.nth(0)).containsText("Reference");
        PlaywrightAssertions.assertThat(current.nth(0)).containsText(BUILT_VERSION);
        PlaywrightAssertions.assertThat(current.nth(0)).containsText(dateTime(ON_REF));
        PlaywrightAssertions.assertThat(current.nth(0)).containsText("✅ success");
        PlaywrightAssertions.assertThat(current.nth(1)).containsText("Production (current environment)");
        PlaywrightAssertions.assertThat(current.nth(1)).containsText("1.2.0");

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
        // A deployment-log environment the site does not have is listed under its own name.
        PlaywrightAssertions.assertThat(latest.nth(4)).containsText("DEV");
        PlaywrightAssertions.assertThat(latest.nth(4)).containsText("1.0.0 (undeployed)");

        PlaywrightAssertions.assertThat(excerpt.locator("footer"))
                .containsText("orders-api on the deployments site →");
        assertNothingWentWrongInTheBrowser();
    }

    /** Every environment tree carries the excerpt, with its own environment marked. */
    @Test
    @Order(3)
    void everyEnvironmentTreeShowsItWithItsOwnEnvironmentMarked() {
        open(ROOT + "/" + OTHER + "/systems/orders/");

        PlaywrightAssertions.assertThat(deploymentExcerpt().locator("thead th"))
                .hasText(new String[]{"Component", "Reference (current environment)", "Production"});
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * Every link of the excerpt lands on a page of the deployment site that was generated beside it - the pages
     * its newest publication wrote.
     */
    @Test
    @Order(4)
    void everyLinkLeadsToAPageOfTheDeploymentSite() {
        open(SYSTEM_PAGE);
        Locator excerpt = deploymentExcerpt();
        PlaywrightAssertions.assertThat(excerpt).isVisible();
        Map<String, String> links = new LinkedHashMap<>();
        links.put("heading", excerpt.locator("header h3 a").getAttribute("href"));
        links.put("component", excerpt.locator("tbody tr").nth(0).locator("td a").first().getAttribute("href"));
        links.put("version", excerpt.locator("tbody tr").nth(0).locator("td").nth(2).locator("a").first()
                .getAttribute("href"));

        assertThat(links).containsExactly(
                Map.entry("heading", DEPLOYMENT_ROOT + "/systems/orders/"),
                Map.entry("component", DEPLOYMENT_ROOT + "/systems/orders/components/orders-api/"),
                Map.entry("version", DEPLOYMENT_ROOT + "/deployment/?id=" + PREFIX + "api-PROD-1"));

        for (Map.Entry<String, String> link : links.entrySet()) {
            Response served = open(link.getValue());
            assertThat(served.status()).describedAs(link.getKey()).isEqualTo(200);
            PlaywrightAssertions.assertThat(page.locator("article h1").first()).isVisible();
            PlaywrightAssertions.assertThat(page.getByText("Page Not Found")).hasCount(0);
        }
        assertNothingWentWrongInTheBrowser();
    }

    /** It is not part of the published page, so the search never finds it. */
    @Test
    @Order(5)
    void theSearchIndexLeavesItOut() {
        String publishedHtml = page.request().get(url(COMPONENT_PAGE)).text();
        assertThat(publishedHtml).doesNotContain(BUILT_VERSION);

        open(COMPONENT_PAGE);
        PlaywrightAssertions.assertThat(deploymentExcerpt()).hasAttribute("data-pagefind-ignore", "all");
    }

    /** Light and dark mode both render from the theme's colours; the screenshots are for the eye. */
    @Test
    @Order(6)
    void bothColourModesRenderIt() throws Exception {
        Files.createDirectories(SCREENSHOTS);
        for (ColorScheme scheme : List.of(ColorScheme.LIGHT, ColorScheme.DARK)) {
            page.emulateMedia(new Page.EmulateMediaOptions().setColorScheme(scheme));
            for (Map.Entry<String, String> shown : Map.of("system", SYSTEM_PAGE, "component", COMPONENT_PAGE)
                    .entrySet()) {
                open(shown.getValue());
                page.evaluate("mode => { localStorage.setItem('theme', mode);"
                              + " document.documentElement.dataset.theme = mode; }",
                        scheme == ColorScheme.LIGHT ? "light" : "dark");
                Locator excerpt = deploymentExcerpt();
                PlaywrightAssertions.assertThat(excerpt).isVisible();
                excerpt.screenshot(new Locator.ScreenshotOptions().setPath(
                        SCREENSHOTS.resolve(shown.getKey() + "-" + scheme.name().toLowerCase() + ".png")));
            }
        }
        assertNothingWentWrongInTheBrowser();
    }

    /** A system the deployment log does not know shows no excerpt at all, and the page is as it was. */
    @Test
    @Order(7)
    void aSystemWithoutDeploymentsShowsNone() {
        Response answered = page.waitForResponse(
                response -> response.url().contains("/ui-api/excerpts/deployments?component=tariffs-table"),
                () -> open(ROOT + "/systems/tariffs/"));

        assertThat(answered.status()).isEqualTo(204);
        PlaywrightAssertions.assertThat(page.getByText("Knows what things cost")).isVisible();
        PlaywrightAssertions.assertThat(page.locator("[data-jeap-excerpt]")).hasCount(0);
        PlaywrightAssertions.assertThat(page.locator("code.language-jeap-excerpts, pre.language-jeap-excerpts"))
                .hasCount(0);
        assertNothingWentWrongInTheBrowser();
    }

    /** A failed answer shows nothing either - no frame, no message - and the page is as it was. */
    @Test
    @Order(8)
    void aFailedAnswerShowsNone() {
        page.route("**/ui-api/excerpts/deployments?**", route -> route.fulfill(new Route.FulfillOptions()
                .setStatus(500).setContentType("application/json").setBody("{}")));
        try {
            Response answered = page.waitForResponse(
                    response -> response.url().contains("/ui-api/excerpts/deployments"),
                    () -> open(SYSTEM_PAGE));

            assertThat(answered.status()).isEqualTo(500);
            PlaywrightAssertions.assertThat(page.getByText("Takes orders")).isVisible();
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
    @Order(9)
    void aNewDeploymentShowsWithoutRebuildingThePage() {
        Map<String, String> before = publishedParts(SITE);

        deployment("api-REF-3", "STARTED", NOW, "REF", "1.4.0", false);
        open(COMPONENT_PAGE);

        Locator latest = deploymentExcerpt().locator("table").nth(1).locator("tbody tr");
        PlaywrightAssertions.assertThat(latest.nth(0)).containsText("1.4.0");
        PlaywrightAssertions.assertThat(latest.nth(0)).containsText("⏳ running");
        assertThat(publishedParts(SITE)).isEqualTo(before);
        assertThat(requests.pending()).noneMatch(request -> request.site().equals(SITE));
        assertNothingWentWrongInTheBrowser();
    }

    // ------------------------------------------------------------------------------------------------------

    private Locator deploymentExcerpt() {
        return page.locator("[data-jeap-excerpt='deployments']");
    }

    private List<Request> excerptRequests() {
        List<Request> seen = Collections.synchronizedList(new ArrayList<>());
        page.onRequest(request -> {
            if (request.url().contains("/ui-api/excerpts/deployments")) {
                seen.add(request);
            }
        });
        return seen;
    }

    /**
     * The deployment log as its import stores it. {@code orders-api} runs on REF and PROD - a newer version on
     * REF - with four deployments in every state and an undeployment on DEV, five in all; {@code orders-web} runs on PROD only,
     * and is filed under another system of the deployment log.
     */
    private void storeTheDeploymentLog() {
        store(DeploymentLogResourceKind.ENVIRONMENTS, null, """
                {"environments": [{"name": "DEV", "stagingOrder": 1, "development": true},
                                  {"name": "REF", "stagingOrder": 2},
                                  {"name": "PROD", "stagingOrder": 3, "productive": true}],
                 "versionFlowStart": "DEV", "versionFlowEnd": "PROD"}""");
        store(DeploymentLogResourceKind.SYSTEMS_INDEX, null, """
                {"systems": [{"name": "orders", "components": [{"name": "orders-api", "active": true}]},
                             {"name": "ops-orders", "components": [{"name": "orders-web", "active": true}]}]}""");
        store(DeploymentLogResourceKind.CURRENT_STATE, "orders", """
                {"system": "orders", "components": [{"name": "orders-api", "active": true, "environments": [
                   {"environment": "REF", "version": "%s", "deployedAt": "%s", "externalId": "%sapi-REF-1",
                    "drift": "CONSISTENT"},
                   {"environment": "PROD", "version": "1.2.0", "deployedAt": "%s", "externalId": "%sapi-PROD-1",
                    "drift": "CONSISTENT"}]}]}""".formatted(BUILT_VERSION, ON_REF, PREFIX, ON_PROD, PREFIX));
        store(DeploymentLogResourceKind.CURRENT_STATE, "ops-orders", """
                {"system": "ops-orders", "components": [{"name": "orders-web", "active": true, "environments": [
                   {"environment": "PROD", "version": "2.0.0", "deployedAt": "%s", "externalId": "%sweb-PROD-1",
                    "drift": "CONSISTENT"}]}]}""".formatted(WEB_ON_PROD, PREFIX));
        for (String system : List.of("orders", "ops-orders")) {
            store(DeploymentLogResourceKind.VERSION_FLOWS, system,
                    "{\"system\": \"%s\", \"components\": []}".formatted(system));
        }

        deployment("api-DEV-0", "SUCCESS", ON_PROD.minus(1, ChronoUnit.DAYS), "DEV", "1.0.0", true);
        deployment("api-PROD-1", "SUCCESS", ON_PROD, "PROD", "1.2.0", false);
        deployment("api-REF-1", "SUCCESS", ON_REF, "REF", BUILT_VERSION, false);
        deployment("api-REF-2", "FAILURE", FAILED, "REF", "1.3.1", false);
        deployment("api-PROD-2", "STARTED", RUNNING, "PROD", BUILT_VERSION, false);
        deploymentOf("ops-orders", "orders-web", "web-PROD-1", "SUCCESS", WEB_ON_PROD, "PROD", "2.0.0");
    }

    private void deployment(String id, String state, Instant startedAt, String environment, String version,
                            boolean undeployment) {
        store("orders", "orders-api", id, state, startedAt, environment, version, undeployment);
    }

    private void deploymentOf(String system, String component, String id, String state, Instant startedAt,
                              String environment, String version) {
        store(system, component, id, state, startedAt, environment, version, false);
    }

    private void store(String system, String component, String id, String state, Instant startedAt,
                       String environment, String version, boolean undeployment) {
        String externalId = PREFIX + id;
        String json = """
                {"externalId": "%s", "kind": "%s", "state": "%s", "startedAt": "%s",
                 "system": "%s", "component": "%s", "environment": "%s", "version": {"name": "%s"}}
                """.formatted(externalId, undeployment ? "UNDEPLOYMENT" : "DEPLOYMENT", state, startedAt, system,
                component, environment, version);
        deployments.store(new DeploymentLogDeployment(externalId, LocalDate.ofInstant(startedAt, ZoneOffset.UTC),
                "sha256:" + externalId, system, component, environment, startedAt,
                json.getBytes(StandardCharsets.UTF_8)), Instant.now());
    }

    private void store(DeploymentLogResourceKind kind, String key, String json) {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        resources.store(List.of(new DeploymentLogResource(kind, key, "\"" + kind + "-" + json.hashCode() + "\"",
                bytes, bytes.length, Instant.now())));
    }

    /** As the excerpt prints a day: in the service's zone, which is this JVM's. */
    private static String shortDate(Instant time) {
        return DateTimeFormatter.ofPattern("dd.MM.").withZone(ZoneId.systemDefault()).format(time);
    }

    private static String dateTime(Instant time) {
        return DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.systemDefault()).format(time);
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
                .filter(request -> request.site().equals(SITE) || request.site().equals(DEPLOYMENT_SITE))
                .map(request -> request.site() + "/" + request.part().part())
                .toList();
    }

    private Map<String, String> publishedParts(String site) {
        Map<String, String> byPart = new LinkedHashMap<>();
        for (PublishedPart published : builds.publishedPartsOf(site)) {
            byPart.put(published.part(), published.objectPrefix());
        }
        return byPart;
    }
}
