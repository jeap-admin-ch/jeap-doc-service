package ch.admin.bit.jeap.doc.web.site.browser;

import ch.admin.bit.jeap.doc.domain.DocumentationBuildRunner;
import ch.admin.bit.jeap.doc.domain.DocumentationBuildTrigger;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportJob;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportKind;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ImportOutcome;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureImportRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository;
import ch.admin.bit.jeap.doc.domain.port.PublishedPart;
import ch.admin.bit.jeap.security.test.client.configuration.JeapOAuth2IntegrationTestClientConfiguration;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import org.awaitility.core.ConditionTimeoutException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <b>The whole chain, for one landscape that changes once.</b> The architecture repository and the reaction
 * observer answer over HTTP, the import stores the model, its artifacts and the reaction graph and asks for
 * every part of the site, the runner generates the parts with Docusaurus, the result is published to the object
 * storage, and the service serves it to MockMvc and to Chrome.
 * <p>
 * Every other test proves one seam and fakes the rest. This one exists because each seam can be green while
 * the site is empty or wrong: a mapper that drops the systems, a tree written one folder too deep, a part that
 * is skipped although its pages moved, an anchor between two parts that the client router takes for its own.
 * What a page says, and which parts a change moves, is asserted at the lower levels -
 * {@code Arc42SystemTreeTest}, {@code Arc42ComponentTreeTest}, {@code PlantUmlViewsTest} and
 * {@code PartDigestTest}. Here only what needs the real chain is read.
 * <p>
 * <b>Six site generations, and no more.</b> The landscape is published once - a shell and three systems - and
 * every read below runs on that publication. The last case changes one system while the architecture
 * repository and the reaction observer are down, and only that system and the shell are generated again.
 * <p>
 * <b>The cases are ordered</b> so that the change comes last. The reads before it do not depend on their order
 * among themselves, and none of them reads what the change moves.
 * <p>
 * It has a site and an environment of its own. The classes of this module share one database, an import
 * replaces a whole environment, and the newest successful build of a part is what is served for it.
 * <p>
 * The OAuth2 client-credentials flow is not proven here: the token is stubbed. The flow is covered by the
 * architecture repository client's own tests and by the smoke test after a deployment.
 */
@Import(JeapOAuth2IntegrationTestClientConfiguration.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LandscapeChainIT extends BrowserTestBase {

    private static final String SITE = "landscape";

    /**
     * An environment id that is none of the four a site defaults to. An import of one of those would ask for
     * the parts of every other site this instance knows, and the runner would generate them too.
     */
    private static final String ENVIRONMENT = "lab";

    /** Where this site is served: it is not the one at the root. */
    private static final String ROOT = "/site/" + SITE;

    /** Where the component tree of orders-intake hangs, below the system's building block view. */
    private static final String COMPONENT_TREE = ROOT
            + "/systems/orders/system-architecture/building-block-view/components/orders-intake/"
            + "component-architecture/";

    /**
     * How many passes the owed parts are given. A pass builds every part owed when it starts, so one is
     * usually enough; the bound is what ends the loop when a build keeps failing and its request comes back.
     */
    private static final int PASSES_UNTIL_BUILT = 5;

    /**
     * How long an import is retried. The import lock is shared by every context of this module, because they
     * share a database, and an attempt that finds it held does nothing at all.
     */
    private static final Duration IMPORT_BUDGET = Duration.ofSeconds(60);

    private static final WireMockServer ARCH_REPO = new WireMockServer(options().dynamicPort());

    /** Whether the landscape as it starts has been published in this class - see {@link #publishOnce()}. */
    private static boolean published;

    @Autowired
    private ArchitectureImportJob importJob;

    @Autowired
    private ArchitectureImportRepository imports;

    @Autowired
    private DocumentationBuildRunner runner;

    @Autowired
    private DocumentationBuildTrigger trigger;

    @Autowired
    private DocumentationBuildRepository builds;

    @Autowired
    private DocumentationBuildRequestRepository requests;

    @Autowired
    private MockMvc mockMvc;

    @BeforeAll
    static void startArchRepo() {
        ARCH_REPO.start();
        theLandscapeAsItStarts();
    }

    @AfterAll
    static void stopArchRepo() {
        ARCH_REPO.stop();
    }

    @DynamicPropertySource
    static void siteProperties(DynamicPropertyRegistry registry) {
        registry.add("jeap.doc.archrepo.environments." + ENVIRONMENT + ".url", ARCH_REPO::baseUrl);
        registry.add("jeap.doc.archrepo.environments." + ENVIRONMENT + ".client-registration", () -> "archrepo");
        registry.add("spring.security.oauth2.client.registration.archrepo.client-id", () -> "jme-doc-service");
        registry.add("spring.security.oauth2.client.registration.archrepo.client-secret", () -> "secret");
        registry.add("spring.security.oauth2.client.registration.archrepo.authorization-grant-type",
                () -> "client_credentials");
        registry.add("spring.security.oauth2.client.registration.archrepo.provider", () -> "archrepo");
        registry.add("spring.security.oauth2.client.provider.archrepo.token-uri",
                () -> "http://localhost/auth/realms/test/protocol/openid-connect/token");
        // The reaction observer answers from the same stub server: its path is its own.
        registry.add("jeap.doc.reactions.enabled", () -> "true");
        registry.add("jeap.doc.reactions.environments." + ENVIRONMENT + ".url", ARCH_REPO::baseUrl);
        registry.add("jeap.doc.reactions.environments." + ENVIRONMENT + ".client-registration", () -> "archrepo");
        registry.add("jeap.doc.sites." + SITE + ".title", () -> "The Landscape");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].id", () -> ENVIRONMENT);
        registry.add("jeap.doc.sites." + SITE + ".environments[0].short-name", () -> "LAB");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].label", () -> "The Laboratory");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].main", () -> "true");
        registry.add("jeap.doc.sites." + SITE + ".environments[0].latest", () -> "true");
    }

    @Override
    protected void prepareWhatIsServed() {
        publishOnce();
    }

    // ------------------------------------------------------------------------------------------------------
    // The landscape as it is published.
    // ------------------------------------------------------------------------------------------------------

    /**
     * Each system in a part of its own, and the shell carrying the index that lists them - in the index, in
     * the shell's sidebar, and in the tab the reader is in when they follow one.
     */
    @Test
    @Order(1)
    void theLandscapeIsPublishedAndEverySystemIsReachedFromTheShell() {
        assertThat(publishedParts().keySet())
                .containsExactlyInAnyOrder("shell", "system-orders", "system-shipping", "system-tariffs");

        open(ROOT + "/systems/");
        PlaywrightAssertions.assertThat(page.getByText("Takes orders and follows them through")).isVisible();
        PlaywrightAssertions.assertThat(page.getByText("Sends the goods out")).isVisible();
        PlaywrightAssertions.assertThat(page.getByText("Knows what things cost")).isVisible();
        assertNothingWentWrongInTheBrowser();

        // The shell's sidebar names every system, although their pages are in no tree the shell's build sees:
        // the generator writes the list into environments.json. By href rather than by label, because the
        // stylesheet upper-cases the label.
        open(ROOT + "/");
        Locator sidebar = page.locator("nav.menu");
        for (String system : List.of("orders", "shipping", "tariffs")) {
            PlaywrightAssertions.assertThat(sidebar.locator("a[href$='/systems/" + system + "/']")).isVisible();
        }
        int tabsBefore = page.context().pages().size();
        sidebar.locator("a[href$='/systems/orders/']").click();
        page.waitForURL(url -> url.contains("/systems/orders/"));

        assertThat(page.context().pages()).hasSize(tabsBefore);
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * Every page the template generates for this landscape, routed by Docusaurus and served by the service. A
     * page written into the wrong folder, or one the site generator dropped, shows up here and nowhere else.
     */
    @ParameterizedTest(name = "{0}")
    @Order(2)
    @CsvSource(delimiter = '|', textBlock = """
            /systems/                                                                                     | Takes orders and follows them through
            /systems/orders/                                                                              | Documentation
            /systems/orders/system-architecture/                                                          | System Architecture
            /systems/orders/system-architecture/intro/                                                    | Introduction and Goals
            /systems/orders/system-architecture/context-and-scope/                                        | Context and Scope
            /systems/orders/system-architecture/context-and-scope/system-context-view/                    | System Context View
            /systems/orders/system-architecture/building-block-view/                                      | Building Block View
            /systems/orders/system-architecture/building-block-view/whitebox-view/                        | Whitebox View
            /systems/orders/system-architecture/building-block-view/components/orders-intake/             | Takes payments in
            /systems/orders/system-architecture/building-block-view/events/                               | Events
            /systems/orders/system-architecture/building-block-view/events/orders-payment-accepted-event/ | OrdersPaymentAcceptedEvent
            /systems/orders/system-architecture/building-block-view/components/orders-quiet/component-architecture/ | Component Architecture
            /systems/orders/system-architecture/runtime-view/system-reactions/                            | System Reactions
            /systems/shipping/                                                                            | Sends the goods out
            /systems/tariffs/                                                                             | Knows what things cost
            /systems/orders/system-architecture/building-block-view/components/orders-intake/component-architecture/                                    | Component Architecture
            /systems/orders/system-architecture/building-block-view/components/orders-intake/component-architecture/intro/                              | Introduction and Goals
            /systems/orders/system-architecture/building-block-view/components/orders-intake/component-architecture/context-and-scope/                  | Context and Scope
            /systems/orders/system-architecture/building-block-view/components/orders-intake/component-architecture/context-and-scope/context-view/     | Component Context View
            /systems/orders/system-architecture/building-block-view/components/orders-intake/component-architecture/building-block-view/                | Building Block View
            /systems/orders/system-architecture/building-block-view/components/orders-intake/component-architecture/building-block-view/database-schema/| Database Schema
            /systems/orders/system-architecture/building-block-view/components/orders-intake/component-architecture/building-block-view/rest-api/       | REST API
            /systems/orders/system-architecture/building-block-view/components/orders-intake/component-architecture/building-block-view/messages/       | Messages
            """)
    void everyGeneratedPageIsServed(String path, String marker) throws Exception {
        assertThat(page(ROOT + path.strip())).contains(marker.strip());
    }

    /**
     * The site generator strips the number from a chapter's folder for the URL, and puts it back in the
     * navigation. The number in the sidebar is the template's, asserted in {@code Arc42SystemTreeTest}.
     */
    @Test
    @Order(3)
    void theChapterNumbersAreNotInTheUrl() throws Exception {
        mockMvc.perform(get(ROOT + "/systems/orders/system-architecture/5-building-block-view/"))
                .andExpect(status().isNotFound());
    }

    /**
     * A fence that reaches the page but not the plugin renders as text, and the build is green either way.
     * Only a fetch of the built page shows which happened - once per view, because each is drawn from
     * different data. What a view draws is asserted in {@code PlantUmlViewsTest}.
     */
    @ParameterizedTest(name = "{0}")
    @Order(4)
    @CsvSource(delimiter = '|', textBlock = """
            /systems/orders/system-architecture/context-and-scope/system-context-view/                                                           | shipping
            /systems/orders/system-architecture/building-block-view/whitebox-view/                                                               | orders-intake
            /systems/orders/system-architecture/building-block-view/components/orders-intake/component-architecture/context-and-scope/context-view/ | shipping
            """)
    void aDiagramIsRenderedByThePluginRatherThanAsAnImage(String path, String drawn) throws Exception {
        assertThat(page(ROOT + path.strip()))
                .containsPattern("data-plantuml-diagram=\"?plantuml")
                .doesNotContain(".png")
                .contains(drawn.strip());
    }

    /**
     * The two artifacts of orders-intake, which no other test follows from the architecture repository's index
     * to a served page: index, conditional fetch, storage, join, render. What the pages make of an artifact
     * is asserted in {@code Arc42ComponentTreeTest} and {@code RestApiOverviewTest}.
     */
    @Test
    @Order(5)
    void theReplicatedArtifactsReachTheComponentsPages() throws Exception {
        assertThat(page(COMPONENT_TREE + "building-block-view/database-schema/"))
                .describedAs("the schema the architecture repository served, drawn by the plugin")
                .containsPattern("data-plantuml-diagram=\"?plantuml")
                .contains("orders_order")
                .contains("1.2.3");
        assertThat(page(COMPONENT_TREE + "building-block-view/rest-api/"))
                .describedAs("the specification the architecture repository served, and where to read it whole")
                .contains("List the orders")
                .contains("https://archrepo.example.com/swagger-ui/index.html");
    }

    /**
     * <b>The three directions a reader crosses between builds, each in the tab they are in.</b>
     * <p>
     * A site is one build per system plus a shell, and a link between two of them is a plain anchor rather
     * than a route of the build it sits in. Docusaurus read every one of those as external and opened a new
     * tab. The fix is in three places, and one test that walks all three directions is what says they agree:
     * a Markdown link on a page, the way out of a part in its sidebar, and the footer and logo the
     * configuration sets.
     */
    /**
     * The reaction graph the observer answered, stored, written into the shell and served from the object
     * storage. How a snapshot is serialized is asserted in {@code ReactionGraphJsonTest} and
     * {@code ReactionNetworkFilesTest}; this is the one test that follows a graph from the upstream to a reader.
     */
    @Test
    @Order(6)
    void theObservedReactionGraphIsServedWithTheSite() throws Exception {
        JsonNode served = reactionGraph();

        assertThat(served.path("environment").asString()).isEqualTo(ENVIRONMENT);
        assertThat(served.path("available").asBoolean()).isTrue();
        assertThat(served.path("identityScheme").asString()).isEqualTo("observer-v2");
        assertThat(served.at("/graph/nodes/0/interfaceDetails/http/path").asString()).isEqualTo("/prices");
        assertThat(served.at("/graph/nodes/1/reaction/component").asString()).isEqualTo("orders-intake");
        assertThat(served.at("/graph/nodes/2/reaction/status").asString()).isEqualTo("SUPERSEDED");
        assertThat(served.at("/graph/edges/1/edgeType").asString()).isEqualTo("PREDECESSOR");
        assertThat(served.at("/ownership/0/system").asString())
                .describedAs("the reaction is owned by the system the landscape says its component is in")
                .isEqualTo("orders");
    }

    @Test
    @Order(7)
    void crossingBetweenPartsStaysInTheReadersTab() {
        int tabs = page.context().pages().size();

        // Shell -> system: a Markdown link on the systems index, a page the shell writes into another part.
        open(ROOT + "/systems/");
        Locator orders = page.locator("article a[href$='/systems/orders/']").first();
        PlaywrightAssertions.assertThat(orders).isVisible();
        PlaywrightAssertions.assertThat(orders).not().hasAttribute("target", "_blank");
        orders.click();
        page.waitForURL(url -> url.endsWith("/systems/orders/"));
        assertThat(page.context().pages()).describedAs("shell to system").hasSize(tabs);

        // System -> shell: the way out of a part, which is a sidebar link and a different component.
        Locator allSystems = page.locator("nav.menu a[href$='/systems/']").first();
        PlaywrightAssertions.assertThat(allSystems).isVisible();
        allSystems.click();
        page.waitForURL(url -> url.endsWith("/systems/"));
        assertThat(page.context().pages()).describedAs("system to shell").hasSize(tabs);

        // System -> system: the neighbour a context view links, which is the case that was reported.
        open(ROOT + "/systems/orders/system-architecture/context-and-scope/system-context-view/");
        Locator shipping = page.locator("article a[href$='/systems/shipping/']").first();
        PlaywrightAssertions.assertThat(shipping).isVisible();
        shipping.click();
        page.waitForURL(url -> url.endsWith("/systems/shipping/"));
        assertThat(page.context().pages()).describedAs("system to system").hasSize(tabs);

        // And what the configuration carries rather than a wrapper: the footer, and the logo of a part.
        PlaywrightAssertions.assertThat(page.locator("footer a[href$='/about-this-documentation/']").first())
                .hasAttribute("target", "_self");
        PlaywrightAssertions.assertThat(page.locator("a.navbar__brand").first())
                .hasAttribute("target", "_self");
        assertNothingWentWrongInTheBrowser();
    }

    // ------------------------------------------------------------------------------------------------------
    // The landscape changes.
    // ------------------------------------------------------------------------------------------------------

    /**
     * <b>A system nobody exchanges anything with gains a component, and then the architecture repository goes
     * down.</b> The build reads what the import stored and not the repository, so the site is published all the
     * same - and only the parts whose content moved are generated: tariffs, and the shell, whose page about the
     * documentation counts the components of every environment. The other parts keep the objects they were
     * served from, and serve on.
     * <p>
     * Which parts a change moves is decided by the digest of what was written, and is asserted per change in
     * {@code PartDigestTest}. This is the one change run all the way, which is what shows that a skipped part
     * keeps serving and the changed one serves its new route.
     */
    @Test
    @Order(8)
    void whenASystemChangesAndTheRepositoryGoesDown_thenOnlyItsOwnPagesAreRepublishedFromWhatWasImported()
            throws Exception {
        Map<String, String> before = publishedParts();
        String graphBefore = reactionGraph().path("snapshot").asString();

        tariffsHas("""
                {"name": "tariffs-table", "type": "BACKEND_SERVICE"},
                {"name": "tariffs-registry", "type": "BACKEND_SERVICE"}""");
        importUntil(() -> owedParts().contains("system-tariffs"), "the change to tariffs is asked for");

        theArchitectureRepositoryIsDown();
        importJob.importEnvironment(ENVIRONMENT);
        assertThat(imports.state(ENVIRONMENT, ArchitectureImportKind.MODEL).lastOutcome())
                .describedAs("the import while the repository is down fails, and leaves the landscape alone")
                .isEqualTo(ImportOutcome.FAILED);
        assertThat(imports.state(ENVIRONMENT, ArchitectureImportKind.FULL_REACTIONS).lastOutcome())
                .describedAs("and so does the import of the reactions")
                .isEqualTo(ImportOutcome.FAILED);
        buildWhatIsOwed();

        assertThat(rebuiltSince(before))
                .describedAs("the system that changed, and the shell - whose page about the documentation "
                             + "counts the components of every environment")
                .containsExactlyInAnyOrder("system-tariffs", "shell");
        assertThat(page(ROOT + "/systems/"))
                .describedAs("the systems imported before are still documented")
                .contains("Takes orders and follows them through")
                .contains("Sends the goods out")
                .contains("Knows what things cost");
        assertThat(page(ROOT + "/systems/orders/system-architecture/building-block-view/whitebox-view/"))
                .describedAs("a part that was skipped serves on from its earlier publication")
                .contains("orders-intake");
        assertThat(reactionGraph().path("snapshot").asString())
                .describedAs("the republished shell carries the graph that was stored before the observer went down")
                .isEqualTo(graphBefore);

        // The component has a page of its own, which is a route that did not exist until this import.
        open(ROOT + "/systems/tariffs/system-architecture/building-block-view/whitebox-view/");
        assertThat(page.content()).contains("tariffs-registry");
        Response served = open(ROOT
                + "/systems/tariffs/system-architecture/building-block-view/components/tariffs-registry/");
        assertThat(served.status()).isEqualTo(200);
        PlaywrightAssertions.assertThat(page.getByText("Backend Service")).isVisible();
        assertNothingWentWrongInTheBrowser();
    }

    // ------------------------------------------------------------------------------------------------------
    // Driving the service.
    // ------------------------------------------------------------------------------------------------------

    /**
     * Publishes the landscape as it starts, once for the class. Every read above asks its questions of this one
     * publication; publishing per test would run the site generator four times for each.
     */
    private void publishOnce() {
        if (published) {
            return;
        }
        // The catch-up import at startup may already have stored the landscape, or may hold the import lock
        // right now - so the import is asked for until the model, both artifacts and the reactions have been read.
        importUntil(this::everythingWasImportedOnce, "the landscape and its artifacts are imported");
        // Asked for outright rather than left to the import: an import that finds the landscape it already
        // stored asks for nothing.
        trigger.requestEveryPart(SITE);
        buildWhatIsOwed();
        published = true;
    }

    private boolean everythingWasImportedOnce() {
        return List.of(ArchitectureImportKind.MODEL, ArchitectureImportKind.OPENAPI_SPEC,
                        ArchitectureImportKind.DATABASE_SCHEMA, ArchitectureImportKind.FULL_REACTIONS).stream()
                .allMatch(kind -> imports.state(ENVIRONMENT, kind).hasEverSucceeded());
    }

    /**
     * Imports until the condition holds. An import is idempotent, so asking again after an attempt that found
     * the lock held does no harm.
     */
    private void importUntil(BooleanSupplier condition, String what) {
        try {
            await().atMost(IMPORT_BUDGET)
                    .pollDelay(Duration.ZERO)
                    .pollInterval(Duration.ofMillis(500))
                    .until(() -> {
                        importJob.importEnvironment(ENVIRONMENT);
                        return condition.getAsBoolean();
                    });
        } catch (ConditionTimeoutException e) {
            throw new AssertionError("Not within %s: %s. The import of %s: %s".formatted(IMPORT_BUDGET, what,
                    ENVIRONMENT, imports.state(ENVIRONMENT, ArchitectureImportKind.MODEL)), e);
        }
    }

    /**
     * Builds until nothing of this site is owed. The runner is called rather than waited for: the poll interval
     * of this suite's configuration is longer than the suite, so no scheduled pass starts a build in the
     * middle of a case.
     */
    private void buildWhatIsOwed() {
        for (int pass = 0; pass < PASSES_UNTIL_BUILT; pass++) {
            if (owedParts().isEmpty()) {
                return;
            }
            runner.runOnce();
        }
        assertThat(owedParts()).describedAs("the parts of %s still owed a build after %d passes",
                SITE, PASSES_UNTIL_BUILT).isEmpty();
    }

    private List<String> owedParts() {
        return requests.pending().stream().filter(request -> request.site().equals(SITE))
                .map(request -> request.part().part()).toList();
    }

    /**
     * What is published for each part of this site, by the objects it is served from. The prefix carries the
     * identifier of the build that wrote it, so it changes exactly when a part is republished.
     */
    private Map<String, String> publishedParts() {
        Map<String, String> byPart = new LinkedHashMap<>();
        for (PublishedPart published : builds.publishedPartsOf(SITE)) {
            byPart.put(published.part(), published.objectPrefix());
        }
        return byPart;
    }

    /** The parts whose publication is not the one it was: built again, or published for the first time. */
    private List<String> rebuiltSince(Map<String, String> before) {
        return publishedParts().entrySet().stream()
                .filter(published -> !published.getValue().equals(before.get(published.getKey())))
                .map(Map.Entry::getKey)
                .toList();
    }

    /** The reaction graph of the main environment, as the site serves it. */
    private JsonNode reactionGraph() throws Exception {
        String body = mockMvc.perform(get(ROOT + "/reaction-graph.json"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andReturn().getResponse().getContentAsString();
        return JsonMapper.builder().build().readTree(body);
    }

    /** Fetched from the service, where the security headers and the resolution to {@code index.html} apply. */
    private String page(String path) throws Exception {
        return mockMvc.perform(get(path)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
    }

    // ------------------------------------------------------------------------------------------------------
    // The landscape, as the architecture repository answers it.
    // ------------------------------------------------------------------------------------------------------

    /**
     * Three systems: orders, with one component the architecture repository knows everything about and one it
     * knows only the name of; shipping, which consumes an event of orders; and tariffs, which exchanges nothing
     * with anything. Tariffs is what makes the change falsifiable - without it, "only what changed" and
     * "everything" would look the same.
     */
    private static void theLandscapeAsItStarts() {
        // The two artifact indexes, each offering the one artifact of orders-intake, and the content resources
        // they point at.
        stub("/docs-api/openapi-specs", """
                {"artifacts": [
                  {"system": "orders", "component": "orders-intake", "version": "2.4.0",
                   "etag": "\\"sha256:spec\\"", "lastModifiedAt": "2026-08-12T05:31:00Z",
                   "contentUrl": "/docs-api/systems/orders/components/orders-intake/openapi"}
                ]}""");
        stub("/docs-api/database-schemas", """
                {"artifacts": [
                  {"system": "orders", "component": "orders-intake", "version": "1.2.3",
                   "etag": "\\"sha256:schema\\"", "lastModifiedAt": "2026-08-12T05:31:00Z",
                   "contentUrl": "/docs-api/systems/orders/components/orders-intake/database-schema"}
                ]}""");
        tagged("/docs-api/systems/orders/components/orders-intake/openapi", "\"sha256:spec\"", OPENAPI_SPEC);
        tagged("/docs-api/systems/orders/components/orders-intake/database-schema", "\"sha256:schema\"",
                DATABASE_SCHEMA);
        stub("/docs-api/systems", """
                {"systems": [
                  {"name": "orders", "description": "Takes orders and follows them through",
                   "team": {"name": "Team Blue", "contactAddress": "blue@example.com"}},
                  {"name": "shipping", "description": "Sends the goods out"},
                  {"name": "tariffs", "description": "Knows what things cost"}
                ]}""");
        stub("/docs-api/systems/orders", """
                {"name": "orders", "description": "Takes orders and follows them through",
                 "team": {"name": "Team Blue", "contactAddress": "blue@example.com"},
                 "components": [
                   {"name": "orders-intake", "description": "Takes payments in",
                    "type": "BACKEND_SERVICE", "importer": "DEPLOYMENT_LOG",
                    "restApis": [{"method": "GET", "path": "/api/orders"}],
                    "openApi": {"version": "2.4.0", "serverUrl": "https://orders.example.ch/api",
                                "contentUrl": "/docs-api/systems/orders/components/orders-intake/openapi",
                                "swaggerUrl": "https://archrepo.example.com/swagger-ui/index.html"},
                    "databaseSchema": {"schemaVersion": "1.2.3",
                                       "contentUrl": "/docs-api/systems/orders/components/orders-intake/database-schema"}},
                   {"name": "orders-quiet", "type": "BACKEND_SERVICE", "importer": "DEPLOYMENT_LOG"}
                 ],
                 "relations": [
                   {"type": "EVENT_RELATION", "consumerSystem": "shipping", "consumer": "shipping-gateway",
                    "providerSystem": "orders", "provider": "orders-intake",
                    "messageType": "OrdersPaymentAcceptedEvent"}
                 ]}""");
        stub("/docs-api/systems/orders/messages", """
                {"messages": [
                  {"name": "OrdersPaymentAcceptedEvent", "kind": "EVENT", "scope": "internal",
                   "topic": "orders-payment", "description": "The payment was accepted.",
                   "versions": ["1.0.0"],
                   "contracts": [{"role": "PUBLISHER", "component": "orders-intake", "system": "orders",
                                  "topic": "orders-payment", "versions": ["1.0.0"]}]}
                ]}""");
        stub("/docs-api/systems/shipping", """
                {"name": "shipping", "description": "Sends the goods out",
                 "components": [{"name": "shipping-gateway", "type": "BACKEND_SERVICE"}],
                 "relations": []}""");
        stub("/docs-api/systems/shipping/messages", "{\"messages\": []}");
        tariffsHas("""
                {"name": "tariffs-table", "type": "BACKEND_SERVICE"}""");
        stub("/docs-api/systems/tariffs/messages", "{\"messages\": []}");
        tagged("/api/v2/graphs", "\"graph-1\"", REACTION_GRAPH);
    }

    private static void tariffsHas(String components) {
        stub("/docs-api/systems/tariffs", """
                {"name": "tariffs", "description": "Knows what things cost",
                 "components": [%s],
                 "relations": []}""".formatted(components));
    }

    /** Every resource of the architecture repository answers that it is unavailable. */
    private static void theArchitectureRepositoryIsDown() {
        ARCH_REPO.resetAll();
        ARCH_REPO.stubFor(any(anyUrl()).willReturn(aResponse().withStatus(503)));
    }

    /**
     * What the reaction observer saw: orders-intake calling tariffs, and the reaction it replaced. The
     * observer-v2 fields a reader's viewer needs are all in it, so that they are seen to survive the chain.
     */
    private static final String REACTION_GRAPH = """
            {"fingerprint": "graph-1", "graph": {"nodes": [
              {"nodeType": "HTTP_OPERATION", "id": "I1", "interfaceType": "http_request",
               "fqn": "tariffs GET /prices", "provider": "tariffs", "method": "GET", "path": "/prices"},
              {"nodeType": "REACTION", "id": "R1", "system": "orders", "component": "orders-intake", "median": 4,
               "status": "ACTIVE", "reactionModelVersion": 3, "unidentifiedActionsRatio": 0.25,
               "lastObserved": "2026-11-30"},
              {"nodeType": "REACTION", "id": "R0", "system": "orders", "component": "orders-intake", "median": 1,
               "status": "SUPERSEDED", "reactionModelVersion": 2, "unidentifiedActionsRatio": 1}],
             "edges": [{"edgeType": "ACTION", "sourceId": "R1", "targetId": "I1"},
                       {"edgeType": "PREDECESSOR", "sourceId": "R1", "targetId": "R0"}]}}""";

    /**
     * The specification of {@code orders-intake}: two tags, one of which nothing uses, and a deprecated
     * operation.
     */
    private static final String OPENAPI_SPEC = """
            { "openapi": "3.0.1",
              "info": { "title": "Orders API", "version": "2.4.0" },
              "servers": [ { "url": "https://orders.example.ch/api" } ],
              "tags": [ { "name": "Orders", "description": "Everything about an order" },
                        { "name": "Reports", "description": "Nobody uses this tag" } ],
              "paths": {
                "/api/orders": { "get": { "summary": "List the orders", "tags": ["Orders"] } },
                "/api/orders/{id}": { "get": { "summary": "One order", "tags": ["Orders"],
                                               "deprecated": true } },
                "/api/health": { "get": { "summary": "Is it up" } }
              } }""";

    /** And its database schema, including a machinery table that is documented nowhere. */
    private static final String DATABASE_SCHEMA = """
            { "name": "orders_db", "version": "1.2.3",
              "tables": [
                { "name": "orders_order",
                  "columns": [ { "name": "id", "type": "uuid", "nullable": false },
                               { "name": "party_id", "type": "uuid", "nullable": true } ],
                  "primaryKey": { "name": "pk_orders_order", "columnNames": ["id"] },
                  "foreignKeys": [ { "name": "fk_order_party", "columnNames": ["party_id"],
                                     "referencedTableName": "orders_party",
                                     "referencedColumnNames": ["id"] } ] },
                { "name": "orders_party",
                  "columns": [ { "name": "id", "type": "uuid", "nullable": false } ],
                  "primaryKey": { "name": "pk_orders_party", "columnNames": ["id"] } },
                { "name": "flyway_schema_history",
                  "columns": [ { "name": "installed_rank", "type": "integer", "nullable": false } ] }
              ] }""";

    /**
     * A content resource with the entity tag its index announced, which is what makes it replicable.
     * <p>
     * <b>Compression is off.</b> WireMock gzips a response when the client accepts it and then appends
     * {@code --gzip} to the entity tag, so the stored tag never matched the announced one and every import
     * stored every artifact again as though the upstream had changed it.
     */
    private static void tagged(String path, String etag, String body) {
        ARCH_REPO.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo(path))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("ETag", etag).withGzipDisabled(true).withBody(body)));
    }

    private static void stub(String path, String body) {
        ARCH_REPO.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo(path))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json").withBody(body)));
    }
}
