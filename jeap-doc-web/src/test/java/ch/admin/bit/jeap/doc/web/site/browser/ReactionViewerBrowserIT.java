package ch.admin.bit.jeap.doc.web.site.browser;

import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route.FulfillOptions;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ColorScheme;
import com.microsoft.playwright.options.MouseButton;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * The React viewer consumes the real published JSON under the service's CSP. Each test covers wiring that only
 * a laid-out page shows; the rules behind it are tested in {@code jeap-doc-site/src/test/js}.
 */
class ReactionViewerBrowserIT extends SiteBrowserTestBase {
    private static final List<String> TOOLBAR_BUTTONS = List.of("Back", "Reset view", "Share link", "Download PNG",
            "Show source", "Zoom out", "Zoom in", "Fit all", "Show minimap", "Fullscreen");

    @Test
    void navigationOmitsWholeListItemsWithoutReactionsAndReusesTheTabsAvailability() {
        var markerRequests = new AtomicInteger();
        var routeRequests = new AtomicInteger();
        page.onRequest(request -> {
            if (request.url().endsWith("/reaction-explorer.json")) markerRequests.incrementAndGet();
            if (request.url().endsWith("/reactions/") && request.method().equals("HEAD")) {
                routeRequests.incrementAndGet();
            }
        });
        page.addInitScript("""
                const originalNow = Date.now;
                window.testTimeOffset = 0;
                Date.now = () => originalNow() + window.testTimeOffset;
                """);
        open("/" + COMPONENT_REACTIONS_ROUTE + "/");
        var explorer = new Locator.GetByRoleOptions().setName("Reaction Graph Explorer").setExact(true);
        assertThat(page.locator("nav").getByRole(AriaRole.LINK, explorer)).isVisible();
        assertThat(page.locator("footer").getByRole(AriaRole.LINK, explorer)).isVisible();
        page.evaluate("""
                () => {
                    window.testTimeOffset = 6_000;
                    window.dispatchEvent(new Event('focus'));
                    document.dispatchEvent(new Event('visibilitychange'));
                }
                """);
        page.evaluate("() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))");
        Assertions.assertThat(markerRequests.get()).isEqualTo(1);
        Assertions.assertThat(routeRequests.get()).isEqualTo(1);

        // Independent part builds load fresh JavaScript; their navigation still shares the tab's cache.
        open("/" + SYSTEM_REACTIONS_ROUTE + "/");
        assertThat(page.locator("nav").getByRole(AriaRole.LINK, explorer)).isVisible();
        page.reload();
        assertThat(page.locator("footer").getByRole(AriaRole.LINK, explorer)).isVisible();
        Assertions.assertThat(markerRequests.get()).isEqualTo(1);
        Assertions.assertThat(routeRequests.get()).isEqualTo(1);

        for (String route : List.of("/abn/", "/dev/", "/search/?env=abn", "/search/?env=dev")) {
            boolean enabled = route.contains("dev");
            page.setViewportSize(1280, 900);
            open(route);
            var footer = page.locator("footer");
            assertThat(footer.getByRole(AriaRole.LINK, explorer)).hasCount(enabled ? 1 : 0);
            assertThat(footer.locator("li:empty")).hasCount(0);
            assertThat(page.locator("nav").getByRole(AriaRole.LINK, explorer)).hasCount(enabled ? 1 : 0);
            if (enabled) {
                assertThat(footer.getByRole(AriaRole.LINK, explorer)).hasAttribute("href", "/dev/reactions/");
            }
            page.setViewportSize(400, 800);
            page.getByLabel("Toggle navigation bar").click();
            var sidebar = page.locator("div.navbar-sidebar");
            assertThat(sidebar.getByRole(AriaRole.LINK, explorer)).hasCount(enabled ? 1 : 0);
            assertThat(sidebar.locator("li:empty")).hasCount(0);
        }
        assertNothingWentWrongInTheBrowser();
    }

    @Test
    void localSearchLocatesExistingNodesWithoutChangingExpandedContentsPositionsPinsOrHistory() {
        installVisibilityFixture();
        var requests = new AtomicInteger();
        page.onRequest(request -> { if (request.url().endsWith("/reaction-graph.json")) requests.incrementAndGet(); });
        open("/" + SYSTEM_REACTIONS_ROUTE + "/");
        showReactionViewer(0);
        var viewer = page.locator("section[aria-label='Reaction chains']");
        var search = viewer.getByRole(AriaRole.COMBOBOX, new Locator.GetByRoleOptions().setName("Search this graph"));
        var back = viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Back").setExact(true));
        var reset = viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Reset view"));
        String baseline = semanticProjection(viewer);
        showExpandedReactionViewer(0);
        String initial = semanticProjection(viewer);
        Object positions = ((Map<?, ?>) presentationOf(viewer)).get("positions");
        Assertions.assertThat(search.boundingBox().x).isLessThan(back.boundingBox().x);
        search.fill(" c ");
        var cResult = viewer.getByRole(AriaRole.OPTION, new Locator.GetByRoleOptions().setName("C (Topic unknown) — C").setExact(true));
        assertThat(cResult).isVisible();
        viewer.locator("div[aria-label^='Reaction graph.']").evaluate("element => element._cyreg.cy.pan({x: 5000, y: 5000})");
        assertThat(cResult).isVisible();
        assertThat(back).isEnabled();
        search.press("Escape");
        assertThat(viewer.getByRole(AriaRole.LISTBOX)).hasCount(0);
        search.press("ArrowDown");
        search.press("Enter");
        awaitSearchHighlight("C");
        Assertions.assertThat(semanticProjection(viewer)).isEqualTo(initial);
        Assertions.assertThat(((Map<?, ?>) presentationOf(viewer)).get("positions")).isEqualTo(positions);
        assertThat(back).isEnabled();
        openFixtureInterfaceMenu(viewer, "C");
        menuAction(viewer, "Hide");
        awaitGraphKeys(List.of("C"), false);
        // Hiding highlights the surviving predecessor on screen, without pinning it.
        page.waitForFunction("""
                key => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    const marked = cy?.nodes('.newlyExpanded');
                    if (!marked || marked.length !== 1 || marked.first().data('identity')?.key !== key) return false;
                    const point = marked.first().renderedPosition();
                    return !marked.first().data('pinned') && point.x >= 0 && point.x <= cy.width()
                        && point.y >= 0 && point.y <= cy.height();
                }
                """, "r2");
        String hidden = semanticProjection(viewer);
        search.fill("C");
        assertThat(cResult).hasCount(0);
        search.fill(" A ");
        search.press("Enter");
        awaitSearchHighlight("A");
        Assertions.assertThat(semanticProjection(viewer)).isEqualTo(hidden);
        back.click(); // Back undoes Hide, not locating A.
        awaitSemanticProjection(page, 0, initial);
        // A component is located through its groups.
        search.fill("shipping-dispatch");
        viewer.getByRole(AriaRole.OPTION, new Locator.GetByRoleOptions()
                .setName("shipping-dispatch — Component (shipping)").setExact(true)).click();
        page.waitForFunction("""
                () => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    const marked = cy?.nodes('.newlyExpanded');
                    return marked?.length > 0 && marked.length === cy.nodes('[kind="group"]').length
                        && marked.every(node => node.data('kind') === 'group');
                }
                """);
        Assertions.assertThat(semanticProjection(viewer)).isEqualTo(initial);
        search.fill("D");
        search.press("Enter");
        awaitSearchHighlight("D");
        search.fill("E");
        search.press("Enter");
        awaitSearchHighlight("E");
        Assertions.assertThat(viewer.locator("div[aria-label^='Reaction graph.']").evaluate("element => element._cyreg.cy.nodes('.newlyExpanded').map(node => node.data('identity')?.key)"))
                .isEqualTo(List.of("E"));
        openFixtureInterfaceMenu(viewer, "D");
        menuAction(viewer, "Hide");
        reset.click();
        awaitSemanticProjection(page, 0, baseline);
        Assertions.assertThat(requests.get()).isEqualTo(1);
        assertNothingWentWrongInTheBrowser();
    }

    private void awaitSearchHighlight(String key) {
        page.waitForFunction("""
                key => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    const node = cy?.nodes().filter(node => node.data('identity')?.key === key).first();
                    if (!node?.length || !node.hasClass('newlyExpanded')) return false;
                    const point = node.renderedPosition();
                    return Math.abs(point.x - cy.width() / 2) < 5 && Math.abs(point.y - cy.height() / 2) < 5;
                }
                """, key);
    }

    @Test
    void explorerSearchStartsWithoutACanvasAndOpensEntriesOutsideTheCurrentView() {
        installVisibilityFixture();
        open("/reactions/");
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Reaction Graph Explorer").setExact(true))).isVisible();
        assertThat(page).hasTitle(Pattern.compile("^Reaction Graph Explorer.*"));
        var search = page.getByRole(AriaRole.COMBOBOX, new Page.GetByRoleOptions().setName("Find an entry"));
        assertThat(search).isVisible();
        assertThat(page.locator("canvas")).hasCount(0);
        assertThat(page.getByRole(AriaRole.LISTBOX)).hasCount(0);
        assertThat(search).not().hasAttribute("aria-controls", Pattern.compile(".*"));
        search.fill("does-not-exist");
        assertThat(page.getByText("No matches.", new Page.GetByTextOptions().setExact(true))).isVisible();
        assertThat(search).not().hasAttribute("aria-controls", Pattern.compile(".*"));
        search.fill(" A ");
        assertThat(page.getByRole(AriaRole.LISTBOX)).isVisible();
        assertThat(search).hasAttribute("aria-controls", page.getByRole(AriaRole.LISTBOX).getAttribute("id"));
        search.press("Enter");
        assertThat(search).not().hasAttribute("aria-controls", Pattern.compile(".*"));
        showReactionViewer(0);
        awaitGraphKeys(List.of("A"), true);
        awaitGraphKeys(List.of("r1"), false);
        awaitGraphKeys(List.of("C", "D"), false);
        var viewer = page.locator("section[aria-label='Reaction chains']");
        assertThat(viewer.locator("output[aria-label='Zoom']")).isVisible();
        search.fill("D");
        assertThat(page.getByRole(AriaRole.OPTION, new Page.GetByRoleOptions().setName("D (Topic unknown) — D").setExact(true))).isVisible();
        search.press("Escape");
        assertThat(page.getByRole(AriaRole.LISTBOX)).hasCount(0);
        assertThat(search).not().hasAttribute("aria-controls", Pattern.compile(".*"));
        awaitGraphKeys(List.of("D"), false);
        search.press("ArrowDown");
        assertThat(page.getByRole(AriaRole.LISTBOX)).isVisible();
        assertThat(search).hasAttribute("aria-controls", page.getByRole(AriaRole.LISTBOX).getAttribute("id"));
        search.press("Enter");
        awaitGraphKeys(List.of("D"), true);
        awaitGraphKeys(List.of("r4"), false);
        awaitGraphKeys(List.of("A"), false);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Back").setExact(true)).click();
        awaitGraphKeys(List.of("A"), true);
        awaitGraphKeys(List.of("r1"), false);
        String selected = semanticProjection(viewer);
        String link = sharedLink(viewer);
        page.navigate(link);
        page.reload();
        awaitSemanticProjection(page, 0, selected);
        assertThat(page.getByRole(AriaRole.COMBOBOX, new Page.GetByRoleOptions().setName("Find an entry"))).isVisible();
        assertNothingWentWrongInTheBrowser();
    }

    @Test
    void explorerPathSelectionSupportsKeyboardDraftsSeveralEndpointsResetBackAndAFailingFullscreenExit() {
        installVisibilityFixture();
        open("/reactions/");
        var back = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Back").setExact(true));
        assertThat(page.locator("canvas")).hasCount(0);
        assertThat(back).hasCount(0);
        var pathTab = page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName("Find paths").setExact(true));
        var entryTab = page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName("Find an entry").setExact(true));
        entryTab.focus();
        entryTab.press("ArrowRight");
        assertThat(pathTab).isFocused();
        assertThat(pathTab).hasAttribute("aria-selected", "true");
        var panel = page.getByRole(AriaRole.TABPANEL, new Page.GetByRoleOptions().setName("Find paths"));
        var search = panel.getByRole(AriaRole.COMBOBOX, new Locator.GetByRoleOptions().setName("Add interface"));
        var show = panel.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Show paths"));
        var endpoints = panel.getByRole(AriaRole.LIST, new Locator.GetByRoleOptions().setName("Selected interfaces"));
        assertThat(page.getByRole(AriaRole.DIALOG)).hasCount(0);
        assertThat(show).isDisabled();
        search.fill("A");
        search.press("Enter");
        assertThat(endpoints).containsText("A (Topic unknown) — A");
        entryTab.click();
        page.getByRole(AriaRole.COMBOBOX, new Page.GetByRoleOptions().setName("Find an entry")).fill("draft");
        pathTab.click();
        assertThat(endpoints).containsText("A (Topic unknown) — A");
        search.fill("B");
        panel.getByRole(AriaRole.OPTION, new Locator.GetByRoleOptions().setName("B (Topic unknown) — B").setExact(true)).click();
        search.fill("C");
        search.press("ArrowDown");
        search.press("Enter");
        assertThat(endpoints.locator("li")).hasCount(3);
        panel.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Remove B (Topic unknown) — B")).press("Enter");
        assertThat(endpoints.locator("li")).hasCount(2);
        assertThat(show).isEnabled();
        search.fill("pending query");
        entryTab.click();
        assertThat(page.getByRole(AriaRole.COMBOBOX, new Page.GetByRoleOptions().setName("Find an entry"))).hasValue("draft");
        pathTab.click();
        assertThat(search).hasValue("pending query");
        show.click();
        showReactionViewer(0);
        awaitGraphKeys(List.of("A", "B", "C"), true);
        awaitGraphKeys(List.of("r1", "r2"), false);
        awaitGraphKeys(List.of("D", "E", "r4"), false);
        assertThat(page.getByRole(AriaRole.DIALOG)).hasCount(0);
        var viewer = page.locator("section[aria-label='Reaction chains']");

        // Reset returns to the empty Explorer; Back restores the path, its viewport and its endpoints.
        viewer.locator("div[aria-label^='Reaction graph.']").evaluate("""
                element => { element._cyreg.cy.zoom(1.3); element._cyreg.cy.pan({x: -200, y: 80}); }
                """);
        String path = semanticProjection(viewer);
        Object viewport = presentationOf(viewer);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Reset view")).click();
        assertThat(page.locator("canvas")).hasCount(0);
        assertThat(back).isVisible();
        assertThat(back).isEnabled();
        back.click();
        awaitSemanticProjection(page, 0, path);
        awaitPresentation(page, 0, viewport, true);
        assertThat(endpoints.locator("li")).hasCount(2);
        back.click();
        assertThat(page.locator("canvas")).hasCount(0);
        assertThat(back).hasCount(0);
        show.click();
        showReactionViewer(0);
        awaitGraphKeys(List.of("A", "B", "C"), true);

        String pathLink = sharedLink(viewer);
        page.navigate(pathLink);
        page.reload();
        assertThat(pathTab).hasAttribute("aria-selected", "true");
        assertThat(endpoints.locator("li")).hasCount(2);
        panel.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Clear selection")).click();
        assertThat(show).isDisabled();
        awaitGraphKeys(List.of("A", "B", "C"), true);
        awaitGraphKeys(List.of("r1", "r2"), false);
        openFixtureInterfaceMenu(viewer, "A");
        page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName("Find paths from here")).click();
        assertThat(search).isFocused();
        assertThat(endpoints.locator("li")).hasCount(1);

        // A rejected fullscreen exit must not keep the path tab from opening.
        entryTab.click();
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fullscreen").setExact(true)).click();
        assertThat(viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Exit fullscreen"))).isVisible();
        page.evaluate("""
                () => {
                    window.originalExitFullscreen = document.exitFullscreen.bind(document);
                    document.exitFullscreen = () => Promise.reject(new Error('Fullscreen exit failed'));
                }
                """);
        openFixtureInterfaceMenu(viewer, "A");
        page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName("Find paths from here")).click();
        assertThat(pathTab).hasAttribute("aria-selected", "true");
        page.evaluate("""
                () => {
                    document.exitFullscreen = window.originalExitFullscreen;
                    return document.exitFullscreen();
                }
                """);
        assertThat(panel).isVisible();
        assertThat(endpoints).containsText("A (Topic unknown) — A");

        open("/" + SYSTEM_REACTIONS_ROUTE + "/");
        showReactionViewer(0);
        assertThat(page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName("Find paths").setExact(true))).hasCount(0);
        openFixtureInterfaceMenu(page.locator("section[aria-label='Reaction chains']"), "A");
        assertThat(page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName("Find paths from here"))).hasCount(0);
        assertNothingWentWrongInTheBrowser();
    }

    @Test
    void offscreenVariantsWaitForTheViewportShareOneRequestAndRefetchAfterReturningToThePage() {
        page.setViewportSize(1280, 500);
        var requests = new AtomicInteger();
        page.route("**/reaction-graph.json", route -> {
            var response = route.fetch();
            int visit = requests.incrementAndGet();
            var json = JsonMapper.builder().build();
            var payload = json.readTree(response.text());
            if (visit > 1) {
                for (var node : payload.path("graph").path("nodes")) {
                    if (node.path("reaction").isObject()) {
                        ((ObjectNode) node.path("reaction")).put("median", 9876);
                    }
                }
            }
            route.fulfill(new FulfillOptions().setResponse(response).setBody(json.writeValueAsString(payload)));
        });
        open("/" + MESSAGE_REACTIONS_ROUTE + "/");
        var entries = page.locator(".jeapReactionView");
        var viewers = page.locator("section[aria-label='Reaction chains']");
        assertThat(viewers).hasCount(2);

        showReactionViewer(0);

        Assertions.assertThat(viewers.nth(1).evaluate(
                "element => element.getBoundingClientRect().top > innerHeight + 300")).isEqualTo(true);
        assertThat(viewers.nth(1).locator("canvas")).hasCount(0);
        assertThat(entries.nth(1).locator("table[data-reaction-table='live']")).hasCount(0);
        assertThat(entries.nth(1).locator(".jeapReactionTableFallback table")).isVisible();

        showReactionViewer(1);

        assertThat(entries.nth(1).locator("table[data-reaction-table='live']")).isVisible();
        assertThat(entries.nth(1).locator(".jeapReactionTableFallback")).isHidden();
        assertThat(viewers.first().locator("canvas").first()).isVisible();
        Assertions.assertThat(requests.get()).isEqualTo(1);

        // Leaving and returning in the single-page application fetches the current snapshot in the same document.
        page.setViewportSize(1280, 720);
        page.evaluate("window.reactionVisitMarker = 'same-document'");
        page.locator("a.navbar__brand").click();
        page.waitForURL(url -> !url.contains(MESSAGE_REACTIONS_ROUTE));
        // Docusaurus changes the URL before it replaces the page while loading the next route.
        assertThat(page.locator(".jeapReactionView")).hasCount(0);
        page.goBack();
        showExpandedReactionViewer(0);
        showReactionViewer(1);
        assertThat(page.locator("table[data-reaction-table='live']").first()).containsText("9876");
        Assertions.assertThat(requests.get()).isEqualTo(2);
        Assertions.assertThat(page.evaluate("window.reactionVisitMarker")).isEqualTo("same-document");
        assertNothingWentWrongInTheBrowser();
    }

    @Test
    void allEntryPagesRenderThePublishedSnapshotInEachEnvironment() {
        String systemRoute = "/" + SYSTEM_REACTIONS_ROUTE;
        // The busy component previously had no separate component snapshot. Its page now comes from the full graph.
        for (String route : List.of(systemRoute, "/" + COMPONENT_REACTIONS_ROUTE, "/" + MESSAGE_REACTIONS_ROUTE,
                "/" + COMPONENT_REACTIONS_ROUTE.replace(REACTING_COMPONENT, BUSY_COMPONENT),
                reactingEnvironmentPrefix() + "/" + COMPONENT_REACTIONS_ROUTE)) {
            open(route + "/");
            var viewer = page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Reaction chains")).first();
            assertThat(viewer).isVisible();
            showReactionViewer(0);
            Assertions.assertThat(viewer.locator("div[aria-label^='Reaction graph.']").evaluate(
                    "element => element._cyreg.cy.nodes('[kind=\"reaction\"]').length")).isEqualTo(0);
            assertGraphFitted(viewer);
            viewer.getByRole(AriaRole.BUTTON,
                    new Locator.GetByRoleOptions().setName("Fit all")).click();
            viewer.getByRole(AriaRole.BUTTON,
                    new Locator.GetByRoleOptions().setName("Reset view")).click();
            assertGraphFitted(viewer);
            assertThat(viewer.getByLabel("Legend", new Locator.GetByLabelOptions().setExact(true))).isVisible();
            assertThat(viewer.locator("details, ul")).hasCount(0);
            assertThat(page.locator("article table").first()).isVisible();
            assertThat(page.locator("article [data-plantuml-diagram]")).hasCount(0);
            if (route.equals(systemRoute)) {
                assertLiveAndFallbackTablesMatchThePublishedSystem();
            }
            assertNothingWentWrongInTheBrowser();
        }
    }

    private void assertLiveAndFallbackTablesMatchThePublishedSystem() {
        showExpandedReactionViewer(0);
        assertThat(page.locator("table[data-reaction-table='live']")).isVisible();
        Object comparison = page.evaluate("""
                async () => {
                    const payload = await (await fetch('/reaction-graph.json')).json();
                    const owners = new Map(payload.ownership.map(owner => [JSON.stringify(owner.reaction), owner]));
                    const published = payload.graph.nodes.filter(node => node.reaction
                        && owners.get(JSON.stringify(node.identity))?.system === 'shipping')
                        .map(node => `${node.reaction.component}:${node.reaction.median}`).sort();
                    const table = [...document.querySelectorAll('table[data-reaction-table="live"] tbody tr')]
                        .map(row => `${row.cells[1].textContent.trim()}:${row.cells[3].textContent.trim()}`).sort();
                    const fallback = [...document.querySelectorAll('.jeapReactionTableFallback table tbody tr')]
                        .map(row => `${row.cells[1].textContent.trim()}:${row.cells[3].textContent.trim()}`).sort();
                    return {published, table, fallback};
                }
                """);
        @SuppressWarnings("unchecked")
        var result = (Map<String, Object>) comparison;
        Assertions.assertThat((List<?>) result.get("published")).isNotEmpty();
        Assertions.assertThat(result)
                .containsEntry("published", result.get("table"))
                .containsEntry("published", result.get("fallback"));
    }

    @Test
    void labelsRemainTextInTooltipsMenusTablesTheCanvasAndExplorerSearch() {
        page.route("**/reaction-graph.json", route -> {
            var response = route.fetch();
            route.fulfill(new FulfillOptions().setResponse(response).setBody(
                    response.text().replace("shipping-dispatch", "<script>alert(1)</script>")));
        });
        open("/" + MESSAGE_REACTIONS_ROUTE + "/");
        var viewers = page.locator("section[aria-label='Reaction chains']");
        assertThat(viewers).hasCount(2);
        var viewer = viewers.first();
        showExpandedReactionViewer(0);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        // Cytoscape owns the canvas; use its rendered node position for a real pointer selection.
        var position = (Map<?, ?>) canvas.evaluate("""
                element => element._cyreg.cy.nodes().filter(node => node.data('kind') === 'reaction'
                    && node.data('label').includes('<script>alert(1)</script>')).first().renderedPosition()
                """);
        canvas.hover(new Locator.HoverOptions().setPosition(
                ((Number) position.get("x")).doubleValue(), ((Number) position.get("y")).doubleValue()));
        assertThat(viewer.getByRole(AriaRole.TOOLTIP)).containsText("Median per day:");
        // Edge details appear on hover and disappear when the pointer leaves the graph.
        var edge = (Map<?, ?>) canvas.evaluate("""
                element => {
                    const edge = element._cyreg.cy.edges().filter(edge => edge.data('tooltip')).first();
                    return {...edge.renderedMidpoint(), tooltip: edge.data('tooltip')};
                }
                """);
        canvas.hover(new Locator.HoverOptions().setPosition(
                ((Number) edge.get("x")).doubleValue(), ((Number) edge.get("y")).doubleValue()));
        assertThat(viewer.getByRole(AriaRole.TOOLTIP)).containsText(((String) edge.get("tooltip")).lines().findFirst().orElseThrow());
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).hover();
        assertThat(viewer.getByRole(AriaRole.TOOLTIP)).hasCount(0);
        assertThat(viewer.locator(":scope > p")).hasCount(0);
        String group = (String) canvas.evaluate("""
                element => element._cyreg.cy.nodes().filter(node => node.data('kind') === 'reaction'
                    && node.data('label').includes('<script>alert(1)</script>')).first().parent().id()
                """);
        openGroupMenu(viewer, group);
        assertThat(viewer.getByRole(AriaRole.MENU)).containsText("<script>alert(1)</script>");
        assertThat(viewer.locator("script")).hasCount(0);
        var liveTable = page.locator(".jeapReactionView").first().locator("table[data-reaction-table='live']");
        assertThat(liveTable).containsText("<script>alert(1)</script>");
        assertThat(liveTable.locator("script")).hasCount(0);

        open("/reactions/");
        page.getByRole(AriaRole.COMBOBOX, new Page.GetByRoleOptions().setName("Find an entry")).fill("<script>");
        assertThat(page.getByRole(AriaRole.OPTION).first()).containsText("<script>alert(1)</script>");
        assertThat(page.getByRole(AriaRole.LISTBOX).locator("script")).hasCount(0);
        assertNothingWentWrongInTheBrowser();
    }

    @Test
    void toolbarHasOrderedIconControlsThatWrapAndTheCanvasKeepsTitlesAndArrowsOnTheirFrames() {
        open("/" + SYSTEM_REACTIONS_ROUTE + "/");
        var viewer = page.locator("section[aria-label='Reaction chains']");
        showExpandedReactionViewer(0);
        var toolbar = viewer.getByRole(AriaRole.GROUP, new Locator.GetByRoleOptions().setName("Graph view").setExact(true));
        assertToolbarButtons(viewer);
        assertThat(toolbar.locator(":scope > [role='group']")).hasCount(3);
        assertThat(toolbar.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Download PNG"))).isEnabled();
        var desktop = page.viewportSize();
        page.setViewportSize(480, desktop.height);
        Assertions.assertThat(toolbar.evaluate("""
                el => {
                    const parent = el.parentElement;
                    const toolbar = el.getBoundingClientRect();
                    const expectedRight = parent.getBoundingClientRect().right
                        - parseFloat(getComputedStyle(parent).paddingRight);
                    const search = el.querySelector('input').getBoundingClientRect();
                    const fullscreen = el.querySelector('button[aria-label="Fullscreen"]').getBoundingClientRect();
                    return fullscreen.top > search.top && Math.abs(toolbar.right - expectedRight) < 1
                        && Math.abs(fullscreen.right - toolbar.right) < 1;
                }
                """)).isEqualTo(true);
        page.setViewportSize(desktop.width, desktop.height);

        for (var button : toolbar.locator("button").all()) {
            assertThat(button).hasText("");
            assertThat(button.locator("svg")).hasCount(1);
            Assertions.assertThat(button.getAttribute("title"))
                    .isEqualTo(button.getAttribute("aria-label"));
        }
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        Assertions.assertThat(canvas.evaluate("""
                element => element._cyreg.cy.nodes('[kind="group"]').every(group => {
                    const box = group.boundingBox({includeLabels: false, includeOverlays: false, includeUnderlays: false});
                    const title = group.boundingBox({includeNodes: false, includeEdges: false, includeOverlays: false, includeUnderlays: false});
                    return title.x1 >= box.x1 && title.x2 <= box.x2 && title.y1 >= box.y1
                        && title.y2 < group.children().boundingBox({includeLabels: false, includeOverlays: false, includeUnderlays: false}).y1;
                })
                """)).as("group titles inside their frames").isEqualTo(true);
        Assertions.assertThat(canvas.evaluate("""
                element => element._cyreg.cy.edges().every(edge => {
                    const target = edge.target(), source = edge.source();
                    if (target.data('kind') === 'reaction') {
                        const tip = edge.targetEndpoint();
                        if (Math.abs(tip.x - (target.position('x') - target.outerWidth() / 2)) > 0.1
                            || Math.abs(tip.y - target.position('y')) > 0.1) return false;
                    }
                    if (source.data('kind') === 'reaction') {
                        const start = edge.sourceEndpoint();
                        if (Math.abs(start.x - (source.position('x') + source.outerWidth() / 2)) > 0.1
                            || Math.abs(start.y - source.position('y')) > 0.1) return false;
                    }
                    return true;
                })
                """)).as("arrows end on the reaction borders").isEqualTo(true);
        var zoom = viewer.getByLabel("Zoom", new Locator.GetByLabelOptions().setExact(true));
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        String fitted = zoom.textContent();
        viewer.getByLabel("Zoom in", new Locator.GetByLabelOptions().setExact(true)).click();
        assertThat(zoom).not().hasText(fitted);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fullscreen").setExact(true)).click();
        assertThat(viewer.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Exit fullscreen"))).isVisible();
        assertThat(viewer.getByLabel("Legend", new Locator.GetByLabelOptions().setExact(true))).isVisible();
        page.keyboard().press("Escape");
        assertNothingWentWrongInTheBrowser();
    }

    /** Exactly these icon buttons: no extra control, such as a path view or a manual expansion fit, appears. */
    private void assertToolbarButtons(Locator viewer) {
        var buttons = viewer.getByRole(AriaRole.GROUP, new Locator.GetByRoleOptions()
                .setName("Graph view").setExact(true)).locator("button");
        assertThat(buttons).hasCount(TOOLBAR_BUTTONS.size());
        Assertions.assertThat(buttons.evaluateAll("buttons => buttons.map(button => button.getAttribute('aria-label'))"))
                .isEqualTo(TOOLBAR_BUTTONS);
    }

    @Test
    void groupMenuSupportsKeyboardSuppressesTheBrowserMenuAndChangesOnlyItsOwnViewerAndTable() {
        open("/" + MESSAGE_REACTIONS_ROUTE + "/");
        var entries = page.locator(".jeapReactionView");
        var viewers = page.locator("section[aria-label='Reaction chains']");
        var first = viewers.first();
        String group = showGroupContaining(0, "4243");
        showExpandedReactionViewer(1);
        var secondCanvas = viewers.nth(1).locator("div[aria-label^='Reaction graph.']");
        Object otherNodes = secondCanvas.evaluate("element => element._cyreg.cy.elements().map(node => node.id())");
        var table = entries.first().locator("table[data-reaction-table='live']");
        var otherTable = entries.nth(1).locator("table[data-reaction-table='live']");
        assertThat(table).isVisible();
        assertThat(otherTable).isVisible();
        assertThat(entries.first().locator(".jeapReactionTableFallback")).isHidden();
        int initialRows = table.locator("tbody tr").count();
        String otherRows = otherTable.locator("tbody").textContent();

        page.evaluate("""
                () => document.addEventListener('contextmenu', event => {
                    setTimeout(() => document.documentElement.dataset.contextPrevented = String(event.defaultPrevented), 0);
                }, {capture: true})
                """);
        for (boolean fullscreen : List.of(false, true)) {
            if (fullscreen) first.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions()
                    .setName("Fullscreen").setExact(true)).click();
            page.evaluate("() => delete document.documentElement.dataset.contextPrevented");
            openGroupMenu(first, group);
            assertThat(page.locator("html")).hasAttribute("data-context-prevented", "true");
            page.evaluate("() => delete document.documentElement.dataset.contextPrevented");
            first.getByRole(AriaRole.MENU).click(new Locator.ClickOptions()
                    .setButton(MouseButton.RIGHT).setPosition(10, 10));
            assertThat(page.locator("html")).hasAttribute("data-context-prevented", "true");
            first.locator("div[aria-label^='Reaction graph.']").click(
                    new Locator.ClickOptions().setPosition(5, 5));
        }
        first.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions()
                .setName("Exit fullscreen").setExact(true)).click();
        // Normal browser actions elsewhere on the page remain available.
        Assertions.assertThat(page.locator("h1").first().evaluate("""
                el => el.dispatchEvent(new MouseEvent('contextmenu', {bubbles: true, cancelable: true}))
                """)).isEqualTo(true);

        var filter = entries.first().getByRole(AriaRole.SEARCHBOX,
                new Locator.GetByRoleOptions().setName("Filter the rows of this table"));
        filter.fill(BUSY_COMPONENT);
        assertThat(table.locator("tbody tr")).hasCount(3);
        table.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Sort by Median per day")).click();
        table.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Sort by Median per day")).click();
        assertThat(table.locator("tbody tr td:last-child")).hasText(new String[]{"400", "4", "0"});

        openGroupMenu(first, group);
        page.keyboard().press("Escape");
        assertThat(first.getByRole(AriaRole.MENU)).hasCount(0);
        assertThat(first.locator("div[aria-label^='Reaction graph.']")).isFocused();
        page.keyboard().press("Shift+F10");
        var documentation = first.getByRole(AriaRole.MENUITEM,
                new Locator.GetByRoleOptions().setName("Go to component documentation"));
        assertThat(documentation).isFocused();
        assertThat(documentation).hasAttribute("href", "/" + COMPONENT_REACTIONS_ROUTE.replace(REACTING_COMPONENT, BUSY_COMPONENT) + "/");
        page.keyboard().press("ArrowDown");
        assertThat(first.getByRole(AriaRole.MENUITEM, new Locator.GetByRoleOptions().setName("Collapse group"))).isFocused();
        Object beforeCollapse = actionPosition(first, group);
        page.keyboard().press("Enter");
        awaitGroupMembers(group, 0);
        awaitActionPosition(group, beforeCollapse);
        // The table follows its own viewer and keeps its filter and sort across the redraw.
        assertThat(table.locator("tbody tr")).hasCount(0);
        assertThat(filter).hasValue(BUSY_COMPONENT);
        assertThat(otherTable.locator("tbody")).hasText(otherRows);
        page.keyboard().press("Shift+F10");
        assertThat(documentation).isFocused();
        page.keyboard().press("ArrowDown");
        assertThat(first.getByRole(AriaRole.MENUITEM, new Locator.GetByRoleOptions().setName("Expand group"))).isFocused();
        Object beforeExpand = actionPosition(first, group);
        page.keyboard().press("Enter");
        awaitGroupMembers(group, 3);
        awaitExpansionPosition(group, beforeExpand);
        assertThat(table.locator("tbody tr td:last-child")).hasText(new String[]{"400", "4", "0"});
        filter.press("Escape");
        assertThat(table.locator("tbody tr")).hasCount(initialRows);
        Assertions.assertThat(secondCanvas.evaluate("element => element._cyreg.cy.elements().map(node => node.id())"))
                .isEqualTo(otherNodes);
        assertNothingWentWrongInTheBrowser();
    }

    @Test
    void menusNavigateToGeneratedDocumentationInTheCurrentEnvironment() {
        // Both HTTP observations and their navigation metadata come from the generated V2 fixture.
        String prefix = reactingEnvironmentPrefix();
        String restRoute = COMPONENT_REACTIONS_ROUTE.replace("runtime-view/component-reactions", "building-block-view/rest-api");
        open(prefix + "/" + SYSTEM_REACTIONS_ROUTE + "/");
        var viewer = page.locator("section[aria-label='Reaction chains']").first();
        showGroupContaining(0, "4242");
        openGroupMenu(viewer, groupOfReaction(viewer, "4246"));
        assertThat(viewer.getByRole(AriaRole.MENU).locator("a")).hasCount(0);
        page.keyboard().press("Escape");
        openReactionMenu(viewer, "4242");
        assertThat(viewer.getByRole(AriaRole.MENU).locator("a")).hasCount(0);
        page.keyboard().press("Escape");
        openInterfaceMenu(viewer, UNDOCUMENTED_MESSAGE + " (Topic unknown)");
        assertThat(viewer.getByRole(AriaRole.MENUITEM,
                new Locator.GetByRoleOptions().setName("Documentation unavailable"))).isDisabled();
        page.keyboard().press("Escape");
        openInterfaceMenu(viewer, "OrdersPaymentAcceptedEvent (Topic unknown)");
        assertThat(viewer.getByRole(AriaRole.MENUITEM, new Locator.GetByRoleOptions().setName("Go to event documentation")))
                .hasAttribute("href", prefix + "/" + MESSAGE_REACTIONS_ROUTE + "/");
        page.keyboard().press("Escape");
        Assertions.assertThat(viewer.locator("div[aria-label^='Reaction graph.']").evaluate("""
                element => {
                    const rest = element._cyreg.cy.nodes('[kind="http"]').first();
                    return rest.visible() && rest.width() > 0 && rest.width() <= 200
                        && rest.height() >= 60 && rest.height() < 120;
                }
                """)).isEqualTo(true);
        openInterfaceMenu(viewer, "shipping-dispatch\nGET /shipments");
        assertThat(viewer.getByRole(AriaRole.MENUITEM, new Locator.GetByRoleOptions().setName("Go to REST documentation")))
                .hasAttribute("href", prefix + "/" + restRoute + "/");
        page.keyboard().press("Escape");
        openGroupMenu(viewer, groupOfReaction(viewer, "4242"));
        var link = viewer.getByRole(AriaRole.MENUITEM,
                new Locator.GetByRoleOptions().setName("Go to component documentation"));
        assertThat(link).hasAttribute("href", prefix + "/" + COMPONENT_REACTIONS_ROUTE + "/");
        assertThat(link).isFocused();
        page.keyboard().press("ArrowDown");
        assertThat(viewer.getByRole(AriaRole.MENUITEM,
                new Locator.GetByRoleOptions().setName("Collapse group"))).isFocused();
        page.keyboard().press("Home");
        assertThat(link).isFocused();
        page.keyboard().press("Enter");
        page.waitForURL("**" + prefix + "/" + COMPONENT_REACTIONS_ROUTE + "/");
        showReactionViewer(0);
        assertThat(page.locator("article table").first()).isVisible();
        assertThat(page.locator("article [data-plantuml-diagram]")).hasCount(0);
        var componentViewer = page.locator("section[aria-label='Reaction chains']").first();
        Assertions.assertThat(componentViewer.locator("div[aria-label^='Reaction graph.']")
                .evaluate("el => el._cyreg.cy.nodes('[kind=\"reaction\"]').length")).isEqualTo(0);
        String collapsedGroup = (String) componentViewer.locator("div[aria-label^='Reaction graph.']")
                .evaluate("el => el._cyreg.cy.nodes('[kind=\"group\"]').first().id()");
        openGroupMenu(componentViewer, collapsedGroup);
        assertThat(componentViewer.getByRole(AriaRole.MENUITEM,
                new Locator.GetByRoleOptions().setName("Expand group"))).isVisible();
        assertThat(page.getByRole(AriaRole.MENU).locator("a")).hasCount(0);

        // The Explorer uses the published catalog of the selected environment.
        open(prefix + "/reactions/");
        var search = page.getByRole(AriaRole.COMBOBOX, new Page.GetByRoleOptions().setName("Find an entry"));
        search.fill("OrdersPaymentAcceptedEvent " + VARIANT);
        search.press("Enter");
        showReactionViewer(0);
        openInterfaceMenu(viewer, "OrdersPaymentAcceptedEvent [" + VARIANT + "] (Topic unknown)");
        var eventLink = viewer.getByRole(AriaRole.MENUITEM,
                new Locator.GetByRoleOptions().setName("Go to event documentation").setExact(true));
        assertThat(eventLink).hasAttribute("href", prefix + "/" + MESSAGE_REACTIONS_ROUTE + "/");
        eventLink.click();
        page.waitForURL("**" + prefix + "/" + MESSAGE_REACTIONS_ROUTE + "/");
        assertThat(page.locator("article")).containsText("OrdersPaymentAcceptedEvent");
        showReactionViewer(0);
        Assertions.assertThat(viewer.locator("div[aria-label^='Reaction graph.']").evaluate("""
                element => {
                    const cy = element._cyreg.cy;
                    const messages = cy.nodes('[kind="message"]');
                    return messages.length === 1 && messages.first().data('pinned') && cy.nodes('[?pinned]').length === 1
                        && cy.edges().every(edge => edge.source().id() === messages.first().id()
                            || edge.target().id() === messages.first().id());
                }
                """)).isEqualTo(true);

        open(prefix + "/reactions/");
        search.fill(REACTING_COMPONENT);
        search.press("Enter");
        showReactionViewer(0);
        String group = (String) viewer.locator("div[aria-label^='Reaction graph.']")
                .evaluate("el => el._cyreg.cy.nodes('[kind=\"group\"]').first().id()");
        openGroupMenu(viewer, group);
        assertThat(viewer.getByRole(AriaRole.MENUITEM, new Locator.GetByRoleOptions()
                .setName("Go to component documentation").setExact(true)))
                .hasAttribute("href", prefix + "/" + COMPONENT_REACTIONS_ROUTE + "/");
        page.keyboard().press("Escape");
        openInterfaceMenu(viewer, "shipping-dispatch\nGET /shipments");
        var restLink = viewer.getByRole(AriaRole.MENUITEM,
                new Locator.GetByRoleOptions().setName("Go to REST documentation").setExact(true));
        assertThat(restLink).hasAttribute("href", prefix + "/" + restRoute + "/");
        assertThat(restLink).isFocused();
        page.keyboard().press("Enter");
        page.waitForURL("**" + prefix + "/" + restRoute + "/");
        assertThat(page.locator("article")).containsText("/shipments");
        assertNothingWentWrongInTheBrowser();
    }

    /** A non-main environment with observed reactions; the fixture runs no reaction observer for {@code abn}. */
    private String reactingEnvironmentPrefix() {
        return environments().stream().filter(environment -> !environment.main() && !environment.id().equals("abn"))
                .findFirst().orElseThrow().routePrefix();
    }

    /**
     * Every destination the viewer can offer comes from the published catalog. The pages offer the same links
     * for their own views. A plain request suffices: navigation from a menu is driven above.
     */
    @Test
    void everyPublishedDocumentationLinkResolvesAcrossSystemBoundaries() throws IOException, InterruptedException {
        try (var http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()) {
            assertPublishedLinksResolve(http);
        }
    }

    private void assertPublishedLinksResolve(HttpClient http) throws IOException, InterruptedException {
        var payload = JsonMapper.builder().build().readTree(http.send(HttpRequest.newBuilder(
                URI.create(url("/reaction-graph.json"))).build(), HttpResponse.BodyHandlers.ofString()).body());
        Set<String> targets = new LinkedHashSet<>();
        for (String kind : List.of("componentLinks", "interfaceLinks")) {
            for (var link : payload.path("documentation").path(kind)) targets.add(link.path("href").asString());
        }
        Assertions.assertThat(targets)
                .anyMatch(target -> target.contains("/systems/" + REACTING_SYSTEM + "/"))
                .anyMatch(target -> target.contains("/systems/" + OTHER_SYSTEM + "/"))
                .anyMatch(target -> target.contains("component-reactions"))
                .anyMatch(target -> target.contains("/events/"))
                .noneMatch(target -> target.contains("/components/" + UNDOCUMENTED_COMPONENT + "/"));
        for (String target : targets) {
            Assertions.assertThat(http.send(HttpRequest.newBuilder(URI.create(url(target))).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode()).describedAs("published destination %s", target)
                    .isEqualTo(200);
        }
    }

    @Test
    void locatingAndRestoringVeryLargeGroupsKeepsTheInteractiveZoomLimit() {
        open("/" + SYSTEM_REACTIONS_ROUTE + "/");
        showExpandedReactionViewer(0);
        var viewer = page.locator("section[aria-label='Reaction chains']");
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        canvas.evaluate("""
                element => {
                    const cy = element._cyreg.cy;
                    // Spread the members of one expanded group far enough to require a zoom below 3%.
                    const group = cy.nodes('[kind="group"]').filter(node => node.data('label').includes('shipping-label-printer')).first();
                    group.children(':childless').positions((node, index) => ({x: index * 100000, y: 0}));
                }
                """);
        var search = viewer.getByRole(AriaRole.COMBOBOX, new Locator.GetByRoleOptions().setName("Search this graph"));
        search.fill(BUSY_COMPONENT);
        search.press("Enter");
        page.waitForFunction("""
                () => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    return cy && cy.zoom() < 0.03 && cy.minZoom() === cy.zoom();
                }
                """);
        assertWheelZoomOutKeepsViewport(canvas);
        String link = sharedLink(viewer);
        page.navigate(link);
        showReactionViewer(0);
        page.waitForFunction("""
                () => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    return cy && cy.zoom() < 0.03 && cy.minZoom() === cy.zoom();
                }
                """);
        assertWheelZoomOutKeepsViewport(canvas);
        canvas.evaluate("el => el._cyreg.cy.zoom(0.05)");
        Assertions.assertThat(canvas.evaluate("el => el._cyreg.cy.minZoom()")).isEqualTo(0.03);
        wheelOverGraph(canvas, 500);
        page.waitForFunction("""
                () => {
                    const zoom = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy.zoom();
                    return zoom >= 0.03 && zoom < 0.05;
                }
                """);
        canvas.evaluate("el => el._cyreg.cy.zoom(0.03)");
        assertWheelZoomOutKeepsViewport(canvas);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Zoom out").setExact(true)).click();
        Assertions.assertThat(canvas.evaluate("el => el._cyreg.cy.zoom()")).isEqualTo(0.03);
        assertNothingWentWrongInTheBrowser();
    }

    private void assertWheelZoomOutKeepsViewport(Locator canvas) {
        Object before = canvas.evaluate("el => ({zoom: el._cyreg.cy.zoom(), pan: el._cyreg.cy.pan()})");
        wheelOverGraph(canvas, 200);
        Assertions.assertThat(canvas.evaluate("el => ({zoom: el._cyreg.cy.zoom(), pan: el._cyreg.cy.pan()})")).isEqualTo(before);
    }

    private void wheelOverGraph(Locator canvas, double delta) {
        canvas.hover();
        page.waitForFunction("() => !document.querySelector('div[aria-label^=\"Reaction graph.\"]')?._cyreg?.cy.renderer().scrollingPage");
        canvas.evaluate("el => { window.wheelHandled = false; el._cyreg.cy.one('scrollzoom', () => { window.wheelHandled = true; }); }");
        page.mouse().wheel(0, delta);
        page.waitForFunction("() => window.wheelHandled === true");
    }

    private void openInterfaceMenu(Locator viewer, String label) {
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        var position = (Map<?, ?>) canvas.evaluate("""
                (element, label) => element._cyreg.cy.nodes().filter(node => node.data('label') === label).first().renderedPosition()
                """, label);
        double x = ((Number) position.get("x")).doubleValue(), y = ((Number) position.get("y")).doubleValue();
        canvas.hover(new Locator.HoverOptions().setPosition(x, y));
        assertThat(viewer.getByRole(AriaRole.TOOLTIP)).hasCount(0);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).hover();
        assertThat(viewer.getByRole(AriaRole.TOOLTIP)).hasCount(0);
        canvas.click(new Locator.ClickOptions().setButton(MouseButton.RIGHT).setPosition(x, y));
        assertThat(viewer.getByRole(AriaRole.MENU)).isVisible();
        assertThat(viewer.getByRole(AriaRole.TOOLTIP)).hasCount(0);
        assertThat(viewer.locator(":scope > p")).hasCount(0);
    }

    @Test
    void sourceView_copiesTheDisplayedProjectionAndPreservesViewerState() {
        page.addInitScript("""
                Object.defineProperty(navigator, 'clipboard', {configurable: true, value: {
                    writeText: async text => { window.copiedGraphSource = text; }
                }});
                """);
        page.route("**/reaction-graph.json", route -> {
            var response = route.fetch();
            route.fulfill(new FulfillOptions().setResponse(response).setBody(
                    response.text().replace("shipping-dispatch", "<script>alert(1)</script>")));
        });
        open("/" + MESSAGE_REACTIONS_ROUTE + "/");
        var viewers = page.locator("section[aria-label='Reaction chains']");
        var viewer = viewers.first();
        showExpandedReactionViewer(0);
        showReactionViewer(1);
        String group = groupOfReaction(viewer, "4243");
        openGroupMenu(viewer, group);
        viewer.getByRole(AriaRole.MENUITEM, new Locator.GetByRoleOptions().setName("Collapse group")).click();
        awaitGroupMembers(group, 0);
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        Object before = canvas.evaluate("el => ({zoom: el._cyreg.cy.zoom(), pan: el._cyreg.cy.pan(), ids: el._cyreg.cy.elements().map(n => n.id()).sort()})");
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Show source")).click();
        var source = viewer.getByRole(AriaRole.TEXTBOX, new Locator.GetByRoleOptions().setName("Graph source (JSON)"));
        assertThat(source).isVisible();
        Assertions.assertThat(source.evaluate(
                "el => el.dispatchEvent(new MouseEvent('contextmenu', {bubbles: true, cancelable: true}))"))
                .isEqualTo(true);
        assertThat(viewers.nth(1).getByRole(AriaRole.TEXTBOX)).hasCount(0);
        Assertions.assertThat(source.inputValue()).contains("<script>alert(1)</script>");
        assertThat(viewer.locator("script")).hasCount(0);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Copy source")).click();
        var feedback = viewer.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions().setHasText("Code copied"));
        assertThat(feedback).isVisible();
        assertThat(feedback).hasAttribute("role", "status");
        assertThat(viewer.locator("section[aria-label='Graph source'] [role='status']")).hasCount(0);
        Assertions.assertThat(page.evaluate("window.copiedGraphSource")).isEqualTo(source.inputValue());
        page.evaluate("() => { navigator.clipboard.writeText = async () => { throw new Error('denied'); }; }");
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Copy source")).click();
        assertThat(feedback).hasCount(0);
        assertThat(viewer.locator("section[aria-label='Graph source'] [role='status']")).containsText("Copy the selected text");
        Assertions.assertThat(source.evaluate("el => el.selectionStart === 0 && el.selectionEnd === el.value.length")).isEqualTo(true);
        source.press("Escape");
        assertThat(source).hasCount(0);
        assertThat(canvas).isVisible();
        Assertions.assertThat(canvas.evaluate("el => ({zoom: el._cyreg.cy.zoom(), pan: el._cyreg.cy.pan(), ids: el._cyreg.cy.elements().map(n => n.id()).sort()})"))
                .isEqualTo(before);
        assertThat(viewer.getByLabel("Legend", new Locator.GetByLabelOptions().setExact(true))).isVisible();
        assertNothingWentWrongInTheBrowser();
    }

    @Test
    void pngDownloadContainsTheOffscreenPartialGraphAndLegendAndReportsAnUnreadableExport() throws IOException {
        open("/" + MESSAGE_REACTIONS_ROUTE + "/");
        showExpandedReactionViewer(0);
        var viewer = page.locator("section[aria-label='Reaction chains']").first();
        String group = groupOfReaction(viewer, "4243");
        openReactionMenu(viewer, "4243");
        menuAction(viewer, "Pin");
        awaitPinned("4243");
        openGroupMenu(viewer, group);
        menuAction(viewer, "Collapse group");
        awaitGroupMembers(group, 1);
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        var downloadButton = viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Download PNG"));
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Show source")).click();
        assertThat(downloadButton).isDisabled();
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Hide source")).click();

        canvas.evaluate("el => { const cy = el._cyreg.cy; cy.stop(); cy.zoom(2); cy.pan({x: -10000, y: 0}); }");
        Assertions.assertThat(canvas.evaluate("el => el._cyreg.cy.elements().renderedBoundingBox().x2 < 0")).isEqualTo(true);
        String projection = semanticProjection(viewer);
        Object presentation = presentationOf(viewer);
        var download = page.waitForDownload(downloadButton::click);
        Assertions.assertThat(download.suggestedFilename())
                .matches("reaction-chain-orderspaymentacceptedevent(?:-[a-z0-9-]+)?-[0-9]{4}-[0-9]{2}-[0-9]{2}\\.png");
        BufferedImage png = ImageIO.read(download.path().toFile());
        Assertions.assertThat(png).isNotNull();
        Assertions.assertThat(png.getRGB(0, 0)).isEqualTo(0xffffffff);
        Assertions.assertThat(png.getRGB(png.getWidth() - 1, png.getHeight() - 1)).isEqualTo(0xffffffff);

        int legendTop = pngLegendTop(png);
        Assertions.assertThat(png.getHeight()).isGreaterThan(400);
        assertPngColor(png, 0xe6f4fc, 0, legendTop); // Message
        assertPngColor(png, 0xfff3d6, 0, legendTop); // Reaction
        assertPngColor(png, 0xdce7f3, 0, legendTop); // Hidden-content marker
        assertPngColor(png, 0xc43d4f, 0, legendTop); // Pin in the graph
        assertPngColor(png, 0x6b7280, 0, legendTop); // Flow arrows
        assertPngColor(png, 0x172b4d, 0, legendTop); // Graph labels
        assertPngColor(png, 0x606770, legendTop, png.getHeight()); // Legend text
        assertPngColor(png, 0xe6f4fc, legendTop, png.getHeight()); // Message symbol
        assertPngColor(png, 0xf0edfc, legendTop, png.getHeight()); // REST symbol
        assertPngColor(png, 0xdce7f3, legendTop, png.getHeight()); // Hidden-content symbol
        assertPngColor(png, 0xc43d4f, legendTop, png.getHeight()); // Pin symbol

        Assertions.assertThat(semanticProjection(viewer)).isEqualTo(projection);
        Assertions.assertThat(presentationOf(viewer)).isEqualTo(presentation);
        assertThat(page.locator("html")).hasAttribute("data-theme", "dark");
        assertThat(viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Back").setExact(true))).isEnabled();

        // A graph too large to export legibly reports a status instead of downloading.
        canvas.evaluate("el => el._cyreg.cy.nodes('[kind=\"message\"]').first().position('x', 100000)");
        var downloads = new AtomicInteger();
        page.onDownload(ignored -> downloads.incrementAndGet());
        downloadButton.click();
        assertThat(viewer.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions()
                .setHasText("PNG konnte nicht erstellt werden"))).isVisible();
        assertThat(downloadButton).isEnabled();
        Assertions.assertThat(downloads.get()).isZero();
        assertNothingWentWrongInTheBrowser();
    }

    private static int pngLegendTop(BufferedImage png) {
        for (int y = 0; y < png.getHeight(); y++) {
            if (png.getRGB(0, y) == 0xffebedf0) return y;
        }
        throw new AssertionError("Missing legend divider in the PNG");
    }

    private static void assertPngColor(BufferedImage png, int color, int top, int bottom) {
        for (int y = top; y < bottom; y++) {
            for (int x = 0; x < png.getWidth(); x++) {
                if (png.getRGB(x, y) == (0xff000000 | color)) return;
            }
        }
        Assertions.fail("Missing PNG colour #%06x between rows %d and %d", color, top, bottom);
    }

    @Test
    void minimap_tracksViewportAndSupportsClickDragKeyboardAndGroupChanges() {
        open("/" + MESSAGE_REACTIONS_ROUTE + "/");
        var viewers = page.locator("section[aria-label='Reaction chains']");
        var viewer = viewers.first();
        showExpandedReactionViewer(0);
        showExpandedReactionViewer(1);
        var otherCanvas = viewers.nth(1).locator("div[aria-label^='Reaction graph.']");
        Object otherView = otherCanvas.evaluate("el => ({zoom: el._cyreg.cy.zoom(), pan: el._cyreg.cy.pan()})");
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Show minimap")).click();
        var minimap = viewer.getByRole(AriaRole.GROUP, new Locator.GetByRoleOptions().setName("Minimap").setExact(true));
        assertThat(minimap).isVisible();
        assertThat(viewers.nth(1).getByRole(AriaRole.GROUP, new Locator.GetByRoleOptions().setName("Minimap").setExact(true))).hasCount(0);
        Assertions.assertThat(minimap.locator("img").evaluate("img => img.complete && img.naturalWidth > 0")).isEqualTo(true);
        var frame = minimap.locator("[data-minimap-viewport]");
        String originalFrame = frame.getAttribute("style");
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Zoom in")).click();
        assertThat(frame).not().hasAttribute("style", originalFrame);
        var map = minimap.locator("[tabindex='0']");
        var box = map.boundingBox();
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        Object zoom = canvas.evaluate("el => el._cyreg.cy.zoom()");
        Object zoomedPan = canvas.evaluate("el => el._cyreg.cy.pan()");
        map.click(new Locator.ClickOptions().setPosition(box.width * 0.75, box.height * 0.75));
        Assertions.assertThat(canvas.evaluate("el => el._cyreg.cy.pan()")).isNotEqualTo(zoomedPan);
        Object clickedPan = canvas.evaluate("el => el._cyreg.cy.pan()");
        box = map.boundingBox(); // Clicking may scroll the page; use the map's current screen coordinates.
        page.mouse().move(box.x + box.width * .75, box.y + box.height * .75);
        page.mouse().down();
        page.mouse().move(box.x + box.width * .25, box.y + box.height * .25);
        page.mouse().up();
        Assertions.assertThat(canvas.evaluate("el => el._cyreg.cy.pan()")).isNotEqualTo(clickedPan);
        Assertions.assertThat(canvas.evaluate("el => el._cyreg.cy.zoom()")).isEqualTo(zoom);
        Object draggedPan = canvas.evaluate("el => el._cyreg.cy.pan()");
        map.press("ArrowRight");
        Assertions.assertThat(canvas.evaluate("el => el._cyreg.cy.pan()")).isNotEqualTo(draggedPan);
        String originalImage = minimap.locator("img").getAttribute("src");
        String group = groupOfReaction(viewer, "4243");
        openGroupMenu(viewer, group);
        viewer.getByRole(AriaRole.MENUITEM, new Locator.GetByRoleOptions().setName("Collapse group")).click();
        awaitGroupMembers(group, 0);
        assertThat(minimap.locator("img")).not().hasAttribute("src", originalImage);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fullscreen").setExact(true)).click();
        assertThat(minimap).isVisible();
        assertThat(viewer.getByLabel("Legend", new Locator.GetByLabelOptions().setExact(true))).isVisible();
        Assertions.assertThat(otherCanvas.evaluate("el => ({zoom: el._cyreg.cy.zoom(), pan: el._cyreg.cy.pan()})")).isEqualTo(otherView);
        assertNothingWentWrongInTheBrowser();
    }

    @Test
    void boundaryCirclesRevealActionsMarkersRestoreAndEmptyOrSupersededViewsStayUsable() {
        installVisibilityFixture();
        open("/" + SYSTEM_REACTIONS_ROUTE + "/");
        showReactionViewer(0);
        var viewer = page.locator("section[aria-label='Reaction chains']");
        String baseline = semanticProjection(viewer);
        awaitGraphKeys(List.of("r1", "r2", "r4"), false);
        openFixtureInterfaceMenu(viewer, "A");
        menuAction(viewer, "Focus");
        awaitGraphKeys(List.of("A"), true);
        awaitGraphKeys(List.of("r1", "B", "r2", "C"), false);
        String focused = semanticProjection(viewer);
        String group = groupOfReaction(viewer, "r1");
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        String marker = "actions:" + group;
        Assertions.assertThat(canvas.evaluate("""
                (el, groupId) => {
                    const cy = el._cyreg.cy, bounds = {includeLabels: false, includeOverlays: false};
                    return cy.getElementById('actions:' + groupId).boundingBox(bounds).x1
                        > cy.getElementById(groupId).boundingBox(bounds).x2;
                }
                """, group)).isEqualTo(true);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        Object beforeExpand = actionPosition(viewer, group);
        clickGraphNode(viewer, marker, false);
        awaitGraphKeys(List.of("A", "B"), true);
        awaitGraphKeys(List.of("r1", "r2", "C"), false);
        awaitGroupMembers(group, 0);
        awaitExpansionPosition(group, beforeExpand);
        String actions = semanticProjection(viewer);
        assertNoPins(viewer);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Back").setExact(true)).click();
        awaitSemanticProjection(page, 0, focused);
        openGroupMenu(viewer, group);
        menuAction(viewer, "Show outgoing actions");
        awaitSemanticProjection(page, 0, actions);
        String link = sharedLink(viewer);
        page.navigate(link);
        page.reload();
        awaitSemanticProjection(page, 0, actions);
        // Continue one directed step from B, then expose the next group's actions separately.
        String nextReaction = (String) canvas.evaluate("""
                el => el._cyreg.cy.nodes('[kind="marker"]').filter(node =>
                    node.data('explore')?.direction === 'outgoing').first().id()
                """);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        clickGraphNode(viewer, nextReaction, false);
        page.waitForCondition(() -> groupOfReaction(viewer, "r2") != null);
        String nextGroup = groupOfReaction(viewer, "r2");
        awaitGroupMembers(nextGroup, 0);
        awaitGraphKeys(List.of("r2", "C"), false);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        clickGraphNode(viewer, "actions:" + nextGroup, false);
        awaitGraphKeys(List.of("C"), true);
        awaitGraphKeys(List.of("r1", "r2"), false);
        var back = viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Back").setExact(true));
        back.click();
        back.click();
        awaitSemanticProjection(page, 0, actions);
        // The inner marker remains an independent control for the individual reactions.
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        clickGraphNode(viewer, "hidden:" + group, false);
        awaitGroupMembers(group, 1);
        awaitGraphKeys(List.of("A", "B", "r1"), true);
        awaitGraphKeys(List.of("r2", "C"), false);
        String unfolded = semanticProjection(viewer);
        String unfoldedLink = sharedLink(viewer);
        page.navigate(unfoldedLink);
        page.reload();
        awaitSemanticProjection(page, 0, unfolded);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Reset view")).click();
        awaitSemanticProjection(page, 0, baseline);

        // An empty shared selection keeps the live table empty and can be reset.
        openFixtureInterfaceMenu(viewer, "A");
        menuAction(viewer, "Focus");
        awaitGraphKeys(List.of("B", "r2"), false);
        openFixtureInterfaceMenu(viewer, "A");
        menuAction(viewer, "Hide connected subgraph");
        assertThat(viewer.locator("canvas")).hasCount(0);
        String emptyLink = sharedLink(viewer);
        page.navigate(emptyLink);
        page.reload();
        viewer.scrollIntoViewIfNeeded();
        var table = page.locator("table[data-reaction-table='live']");
        assertThat(table).isVisible();
        assertThat(table.locator("tbody tr")).hasCount(0);
        assertThat(page.locator(".jeapReactionTableFallback")).isHidden();
        assertThat(viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Download PNG"))).isDisabled();
        assertThat(back).isDisabled();
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Reset view").setExact(true)).click();
        awaitGraphKeys(List.of("A", "B", "C", "D", "E"), true);
        assertThat(table.locator("tbody tr")).hasCount(0);
        showExpandedReactionViewer(0);
        assertThat(table.locator("tbody tr")).hasCount(4);

        // The superseded panel reveals and hides a superseded reaction on the canvas.
        viewer.locator("summary").filter(new Locator.FilterOptions().setHasText("Superseded reactions")).click();
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Show shipping-dispatch: old")).click();
        awaitGraphKeys(List.of("old"), true);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Hide shipping-dispatch: old")).click();
        awaitGraphKeys(List.of("old"), false);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Show shipping-dispatch: old")).click();
        awaitGraphKeys(List.of("old"), true);
        assertNothingWentWrongInTheBrowser();
    }

    @Test
    void largeExpansionAutomaticallyFitsAndHighlightsNewNodes() {
        installVisibilityFixture();
        open("/" + SYSTEM_REACTIONS_ROUTE + "/");
        showReactionViewer(0);
        var viewer = page.locator("section[aria-label='Reaction chains']");
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        openFixtureInterfaceMenu(viewer, "A");
        menuAction(viewer, "Focus");
        openFixtureInterfaceMenu(viewer, "A");
        menuAction(viewer, "Expand outgoing paths…");
        canvas.evaluate("el => el._cyreg.cy.zoom(3)");
        var dialog = page.getByRole(AriaRole.DIALOG);
        var expand = dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Expand").setExact(true));
        assertThat(expand).isDisabled();
        dialog.getByLabel("Edge depth").fill("0");
        assertThat(expand).isDisabled();
        dialog.getByLabel("Edge depth").fill("4");
        expand.click();
        awaitGraphKeys(List.of("C"), true);
        awaitGraphKeys(List.of("r2"), false);
        assertToolbarButtons(viewer);
        Assertions.assertThat(canvas.evaluate(
                "el => el._cyreg.cy.nodes('.newlyExpanded').length > 0")).isEqualTo(true);
        page.waitForFunction("""
                () => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    return cy && !cy.animated() && cy.zoom() < 3;
                }
                """);
        Assertions.assertThat(canvas.evaluate("""
                el => {
                    const cy = el._cyreg.cy;
                    return cy.nodes('[kind="message"], [kind="reaction"]').every(node => {
                        const p = node.renderedPosition();
                        return p.x >= 0 && p.x <= cy.width() && p.y >= 0 && p.y <= cy.height();
                    });
                }
                """)).isEqualTo(true);
        assertNoPins(viewer);
        page.waitForFunction("""
                () => document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy
                    .nodes('.newlyExpanded').length === 0
                """);
        assertNothingWentWrongInTheBrowser();
    }

    private void assertNoPins(Locator viewer) {
        Assertions.assertThat(viewer.locator("div[aria-label^='Reaction graph.']")
                .evaluate("el => el._cyreg.cy.nodes('[?pinned]').length")).isEqualTo(0);
        assertThat(viewer.getByLabel("Legend", new Locator.GetByLabelOptions().setExact(true)))
                .not().containsText("Pinned");
    }

    private Object actionPosition(Locator viewer, String id) {
        return viewer.locator("div[aria-label^='Reaction graph.']").evaluate("""
                (el, id) => {
                    const cy = el._cyreg.cy;
                    return {point: cy.getElementById(id).renderedPosition(), zoom: cy.zoom()};
                }
                """, id);
    }

    private void awaitExpansionPosition(String id, Object before) {
        page.waitForFunction("""
                ({id, before}) => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    if (!cy || cy.animated() || !cy.getElementById(id).length) return false;
                    const point = cy.getElementById(id).renderedPosition();
                    return point.x >= 0 && point.x <= cy.width() && point.y >= 0 && point.y <= cy.height()
                        && cy.zoom() > 0 && cy.zoom() <= before.zoom + 0.001;
                }
                """, Map.of("id", id, "before", before));
    }

    private void awaitActionPosition(String id, Object before) {
        page.waitForFunction("""
                ({id, before}) => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    if (!cy || !cy.getElementById(id).length) return false;
                    const point = cy.getElementById(id).renderedPosition();
                    return Math.abs(point.x - before.point.x) < 2 && Math.abs(point.y - before.point.y) < 2
                        && Math.abs(cy.zoom() - before.zoom) < 0.001;
                }
                """, Map.of("id", id, "before", before));
    }

    private void menuAction(Locator viewer, String name) {
        viewer.getByRole(AriaRole.MENUITEM, new Locator.GetByRoleOptions()
                .setName(name).setExact(true)).click();
    }

    private void openFixtureInterfaceMenu(Locator viewer, String name) {
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        clickGraphNode(viewer, "[\"INTERFACE\",\"" + name + "\"]", true);
        assertThat(viewer.getByRole(AriaRole.MENU)).isVisible();
    }

    private void clickGraphNode(Locator viewer, String id, boolean contextMenu) {
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        // Finish scrolling before resolving the renderer's click coordinates.
        canvas.scrollIntoViewIfNeeded();
        var position = (Map<?, ?>) canvas.evaluate("""
                async (el, id) => {
                    await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
                    delete el.dataset.clickedNode;
                    el._cyreg.cy.one('tapstart cxttap', 'node', event => { el.dataset.clickedNode = event.target.id(); });
                    return el._cyreg.cy.getElementById(id).renderedPosition();
                }
                """, id);
        canvas.click(new Locator.ClickOptions()
                .setButton(contextMenu ? MouseButton.RIGHT : MouseButton.LEFT)
                .setPosition(((Number) position.get("x")).doubleValue(), ((Number) position.get("y")).doubleValue()));
        assertThat(canvas).hasAttribute("data-clicked-node", id);
    }

    private void awaitPinned(String key) {
        page.waitForFunction("""
                key => [...document.querySelectorAll('div[aria-label^="Reaction graph."]')]
                    .some(el => el._cyreg?.cy.nodes().some(n => n.data('identity')?.key === key && n.data('pinned')))
                """, key);
    }

    private void awaitGraphKeys(List<String> keys, boolean present) {
        page.waitForFunction("""
                args => {
                    const cy = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    return cy && args.keys.every(key => cy.nodes().some(n => n.data('identity')?.key === key) === args.present);
                }
                """, Map.of("keys", keys, "present", present));
    }

    /** Chains A-r1-B-r2-C and D-r4-E, an unconnected reaction r3, and a superseded reaction "old" from A to C. */
    private void installVisibilityFixture() {
        page.route("**/reaction-graph.json", route -> {
            var response = route.fetch();
            var mapper = JsonMapper.builder().build();
            var payload = (ObjectNode) mapper.readTree(response.text());
            payload.putArray("ownership");
            var graph = payload.putObject("graph");
            var nodes = graph.putArray("nodes");
            for (String name : List.of("A", "B", "C", "D", "E")) {
                var node = nodes.addObject();
                node.putObject("identity").put("nodeType", "INTERFACE").put("key", name);
                node.put("nodeType", "MESSAGE");
                node.putObject("interfaceDetails").putObject("message").put("messageType", name).put("variant", "");
            }
            for (String name : List.of("r1", "r2", "r3", "r4", "old")) {
                var node = nodes.addObject();
                node.putObject("identity").put("nodeType", "REACTION").put("key", name);
                node.put("nodeType", "REACTION");
                node.putObject("reaction").put("system", "shipping").put("component", "shipping-dispatch")
                        .put("median", 10).put("status", name.equals("old") ? "SUPERSEDED" : "ACTIVE").put("groupKey", name);
            }
            var edges = graph.putArray("edges");
            for (String[] flow : new String[][]{{"A", "r1", "B"}, {"B", "r2", "C"}, {"D", "r4", "E"}, {"A", "old", "C"}}) {
                addFixtureEdge(edges, flow[0], flow[1], "TRIGGER");
                addFixtureEdge(edges, flow[1], flow[2], "ACTION");
            }
            var predecessor = edges.addObject().put("edgeType", "PREDECESSOR");
            predecessor.putObject("source").put("nodeType", "REACTION").put("key", "r1");
            predecessor.putObject("target").put("nodeType", "REACTION").put("key", "old");
            route.fulfill(new FulfillOptions().setResponse(response).setBody(mapper.writeValueAsString(payload)));
        });
    }

    private void addFixtureEdge(ArrayNode edges, String source, String target, String type) {
        var edge = edges.addObject().put("edgeType", type);
        edge.putObject("source").put("nodeType", type.equals("ACTION") ? "REACTION" : "INTERFACE").put("key", source);
        edge.putObject("target").put("nodeType", type.equals("TRIGGER") ? "REACTION" : "INTERFACE").put("key", target);
    }

    @Test
    void viewerBackRestoresActionsTheirViewportAndResetWithoutChangingBrowserNavigationOrOtherViewers() {
        open("/" + MESSAGE_REACTIONS_ROUTE + "/");
        showReactionViewer(0);
        showReactionViewer(1);
        var viewers = page.locator("section[aria-label='Reaction chains']");
        var viewer = viewers.first();
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        var back = viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Back").setExact(true));
        String initial = semanticProjection(viewer), other = semanticProjection(viewers.nth(1));
        String originalUrl = page.url();
        String group = groupOfReaction(viewer, "4243");
        assertThat(back).isDisabled();
        openGroupMenu(viewer, group);
        menuAction(viewer, "Expand group");
        awaitGroupMembers(group, 3);
        String expanded = semanticProjection(viewer);
        page.waitForFunction("() => !document.querySelector('div[aria-label^=\"Reaction graph.\"]')?._cyreg?.cy.animated()");

        // Back restores the viewport and node positions from before the action, not the latest pan.
        canvas.evaluate("""
                el => {
                    const cy = el._cyreg.cy;
                    cy.nodes('[kind="message"]').first().position({x: 120, y: 140});
                    cy.zoom(1); cy.pan({x: 90, y: 60});
                }
                """);
        Object preceding = presentationOf(viewer);
        canvas.focus();
        page.keyboard().press("Shift+F10");
        menuAction(viewer, "Pin");
        page.waitForFunction("""
                id => document.querySelector('section[aria-label="Reaction chains"] div[aria-label^="Reaction graph."]')
                    ?._cyreg?.cy.getElementById(id).data('pinned') === true
                """, group);
        canvas.evaluate("el => { el._cyreg.cy.zoom(1.8); el._cyreg.cy.pan({x: -170, y: -90}); }");
        back.click();
        awaitPresentation(page, 0, preceding, true);
        assertThat(viewer.getByLabel("Zoom", new Locator.GetByLabelOptions().setExact(true))).hasText("100%");
        awaitSemanticProjection(page, 0, expanded);

        openGroupMenu(viewer, group);
        menuAction(viewer, "Focus");
        page.waitForFunction("""
                () => document.querySelector('section[aria-label="Reaction chains"] strong')?.textContent.includes('(Group)')
                """);
        String focused = semanticProjection(viewer);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Reset view").setExact(true)).click();
        awaitSemanticProjection(page, 0, initial);
        back.click();
        awaitSemanticProjection(page, 0, focused);
        // Presentation-only changes create no undo step.
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Zoom in").setExact(true)).click();
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all").setExact(true)).click();
        back.click();
        awaitSemanticProjection(page, 0, expanded);
        back.click();
        awaitSemanticProjection(page, 0, initial);
        assertThat(back).isDisabled();
        Assertions.assertThat(semanticProjection(viewers.nth(1))).isEqualTo(other);
        Assertions.assertThat(URI.create(page.url()).getPath())
                .isEqualTo(URI.create(originalUrl).getPath());
        assertNothingWentWrongInTheBrowser();
    }

    @Test
    void lastEditedVariantOwnsTheLinkAndRestoresInAFreshBrowserOfAnotherSizeWithUndoableReset() {
        open("/" + MESSAGE_REACTIONS_ROUTE + "/");
        showReactionViewer(0);
        showReactionViewer(1);
        var viewers = page.locator("section[aria-label='Reaction chains']");
        var viewer = viewers.nth(1);
        String initial = semanticProjection(viewer), other = semanticProjection(viewers.first());
        openGroupMenu(viewers.first(), groupOfReaction(viewers.first(), "4243"));
        menuAction(viewers.first(), "Expand group");
        awaitAutomaticLink(1, "");
        String group = groupOfReaction(viewer, "5242");
        openGroupMenu(viewer, group);
        viewer.getByRole(AriaRole.MENUITEM, new Locator.GetByRoleOptions().setName("Expand group").setExact(true)).click();
        page.waitForFunction("""
                () => document.querySelectorAll('section[aria-label="Reaction chains"] div[aria-label^="Reaction graph."]')[1]
                    ?._cyreg?.cy.nodes('[kind="reaction"]').some(node => JSON.parse(node.id())[1] === '5242')
                """);
        String shared = semanticProjection(viewer);
        awaitAutomaticLink(1, VARIANT);
        String automatic = page.url();
        Assertions.assertThat(sharedLink(viewer)).isEqualTo(automatic);
        // The link carries the zoom and the centred model point, also for a canvas of another size.
        viewer.locator("div[aria-label^='Reaction graph.']").evaluate("""
                el => { el._cyreg.cy.zoom(1.3); el._cyreg.cy.pan({x: -210, y: 75}); }
                """);
        Object presentation = presentationOf(viewer);
        page.waitForURL(address -> !address.equals(automatic));
        String link = page.url();
        try (var fresh = context.browser().newContext(new Browser.NewContextOptions()
                .setViewportSize(900, 650).setColorScheme(ColorScheme.LIGHT))) {
            var document = fresh.newPage();
            document.addInitScript("""
                    window.reactionTestScrollTo = window.scrollTo.bind(window);
                    window.reactionPageScrolls = 0;
                    window.scrollTo = (...args) => {
                        window.reactionPageScrolls++;
                        window.reactionTestScrollTo(...args);
                    };
                    """);
            document.navigate(link);
            var restored = document.locator("section[aria-label='Reaction chains']").nth(1);
            // Opening the link itself activates and scrolls to the second variant, even below the fold.
            awaitSemanticProjection(document, 1, shared);
            awaitPresentation(document, 1, presentation, false);
            assertThat(restored).isInViewport();
            document.waitForFunction("""
                    () => {
                        const top = document.querySelectorAll('section[aria-label="Reaction chains"]')[1].getBoundingClientRect().top;
                        return top >= 60 && top < 150;
                    }
                    """);
            Assertions.assertThat(document.url()).isEqualTo(link);
            int initialScrolls = assertNoRepeatedScrollAfterAddressUpdate(document, restored);
            String pannedLink = document.url();
            showReactionViewer(document, 0);
            awaitSemanticProjection(document, 0, other);
            Assertions.assertThat(document.url()).isEqualTo(pannedLink);
            assertThat(restored.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Back").setExact(true))).isDisabled();
            restored.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Reset view").setExact(true)).click();
            awaitSemanticProjection(document, 1, initial);
            restored.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Back").setExact(true)).click();
            awaitSemanticProjection(document, 1, shared);
            Assertions.assertThat(document.evaluate("window.reactionPageScrolls")).isEqualTo(initialScrolls);
            awaitAutomaticLink(document, 1, VARIANT);
            document.reload();
            // Opening the link itself activates and scrolls to the second variant, even below the fold.
            awaitSemanticProjection(document, 1, shared);
            assertThat(restored).isInViewport();
            document.waitForFunction("""
                    () => {
                        const top = document.querySelectorAll('section[aria-label="Reaction chains"]')[1].getBoundingClientRect().top;
                        return top >= 60 && top < 150;
                    }
                    """);
            assertNoRepeatedScrollAfterAddressUpdate(document, restored);
            assertThat(restored.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Back").setExact(true))).isDisabled();
        }
        assertNothingWentWrongInTheBrowser();
    }

    private int assertNoRepeatedScrollAfterAddressUpdate(Page document, Locator viewer) {
        int scrolls = ((Number) document.evaluate("window.reactionPageScrolls")).intValue();
        String previousAddress = document.url();
        document.evaluate("window.reactionTestScrollTo(0, 0)");
        viewer.locator("div[aria-label^='Reaction graph.']")
                .evaluate("element => element._cyreg.cy.panBy({x: 40, y: 30})");
        // Wait for the debounced address publication and its render frames, not an elapsed interval.
        document.waitForURL(address -> !address.equals(previousAddress));
        document.evaluate("() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))");
        Assertions.assertThat(document.evaluate("window.reactionPageScrolls")).isEqualTo(scrolls);
        Assertions.assertThat(((Number) document.evaluate("window.scrollY")).doubleValue()).isZero();
        return scrolls;
    }

    private String sharedLink(Locator viewer) {
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Share link").setExact(true)).click();
        var link = viewer.getByRole(AriaRole.TEXTBOX, new Locator.GetByRoleOptions().setName("Shared view link").setExact(true));
        assertThat(link).isVisible();
        String address = link.inputValue();
        Assertions.assertThat(URI.create(address).getRawFragment()).startsWith("reaction-view=d1.");
        Assertions.assertThat(page.url()).isEqualTo(address);
        return address;
    }

    @Test
    void sharingAndAutomaticAddressesReplaceTheAddressWithoutResettingViewersOrCopyingUnasked() {
        page.addInitScript("""
                window.clipboardWrites = 0;
                Object.defineProperty(navigator, 'clipboard', {configurable: true, value: {
                    writeText: async text => { window.clipboardWrites++; window.copiedReactionLink = text; }
                }});
                """);
        open("/" + MESSAGE_REACTIONS_ROUTE + "/");
        showReactionViewer(0);
        showReactionViewer(1);
        var viewers = page.locator("section[aria-label='Reaction chains']");
        var first = viewers.first();
        var back = first.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Back").setExact(true));
        String initial = semanticProjection(first), other = semanticProjection(viewers.nth(1));
        Assertions.assertThat(URI.create(page.url()).getFragment()).isNull();
        Object historyLength = page.evaluate("window.reactionShareDocument = 'same-document'; history.length");
        String group = groupOfReaction(first, "4243");
        openGroupMenu(first, group);
        menuAction(first, "Expand group");
        awaitGroupMembers(group, 3);
        String expanded = semanticProjection(first);

        // Actions and panning update the address automatically, without copying it or adding history.
        awaitAutomaticLink(1, null);
        String afterAction = page.url();
        first.locator("div[aria-label^='Reaction graph.']").evaluate("""
                el => { el._cyreg.cy.zoom(1.3); el._cyreg.cy.pan({x: -200, y: 80}); }
                """);
        Object viewport = presentationOf(first);
        page.waitForURL(address -> !address.equals(afterAction));
        String automatic = page.url();
        Assertions.assertThat(page.evaluate("window.clipboardWrites")).isEqualTo(0);
        Assertions.assertThat(page.evaluate("history.length")).isEqualTo(historyLength);
        Assertions.assertThat(page.evaluate("window.reactionShareDocument")).isEqualTo("same-document");
        assertThat(first.getByText("Link copied")).hasCount(0);
        try (var fresh = context.browser().newContext()) {
            var document = fresh.newPage();
            document.navigate(automatic);
            document.locator("section[aria-label='Reaction chains']").first().scrollIntoViewIfNeeded();
            awaitSemanticProjection(document, 0, expanded);
            awaitPresentation(document, 0, viewport, false);
        }

        first.locator("div[aria-label^='Reaction graph.']").evaluate("el => { window.reactionShareRenderer = el._cyreg.cy; }");
        String link = sharedLink(first);
        var feedback = first.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions().setHasText("Link copied"));
        assertThat(feedback).isVisible();
        assertThat(feedback).hasAttribute("role", "status");
        Assertions.assertThat(page.evaluate("window.copiedReactionLink")).isEqualTo(link);
        Assertions.assertThat(page.evaluate("history.length")).isEqualTo(historyLength);
        Assertions.assertThat(page.evaluate("window.reactionShareDocument")).isEqualTo("same-document");
        Assertions.assertThat(first.locator("div[aria-label^='Reaction graph.']")
                .evaluate("el => el._cyreg.cy === window.reactionShareRenderer")).isEqualTo(true);
        awaitSemanticProjection(page, 0, expanded);
        awaitSemanticProjection(page, 1, other);
        awaitPresentation(page, 0, viewport, true);
        assertThat(viewers.nth(1).getByText("Link copied")).hasCount(0);
        assertThat(back).isEnabled();
        assertThat(feedback).hasCount(0);

        // A denied clipboard still updates the address, without claiming that the link was copied.
        page.evaluate("() => { navigator.clipboard.writeText = async () => { throw new Error('denied'); }; }");
        first.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Share link").setExact(true)).click();
        var fallback = first.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions().setHasText("Copy the shared view link below."));
        assertThat(fallback).isVisible();
        assertThat(fallback).not().hasClass(Pattern.compile(".*errorFeedback.*"));
        assertThat(first.getByText("Link copied")).hasCount(0);
        Assertions.assertThat(page.url()).isEqualTo(first.getByRole(AriaRole.TEXTBOX,
                new Locator.GetByRoleOptions().setName("Shared view link").setExact(true)).inputValue());
        assertThat(fallback).hasCount(0, new LocatorAssertions.HasCountOptions().setTimeout(5000));

        back.click();
        awaitSemanticProjection(page, 0, initial);
        awaitAutomaticLink(0, "");
        Assertions.assertThat(page.evaluate("history.length")).isEqualTo(historyLength);

        // An encoding failure removes the stale address and warns, while the edited graph stays usable.
        page.evaluate("() => { window.CompressionStream = class { constructor() { throw new Error('test compression failure'); } }; }");
        openGroupMenu(first, group);
        menuAction(first, "Expand group");
        awaitGroupMembers(group, 3);
        var error = first.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions().setHasText("test compression failure"));
        assertThat(error).isVisible();
        assertThat(error).hasClass(Pattern.compile(".*warningFeedback.*"));
        page.waitForURL(address -> URI.create(address).getFragment() == null);
        assertThat(back).isEnabled();
        assertThat(first.getByRole(AriaRole.TEXTBOX, new Locator.GetByRoleOptions().setName("Shared view link").setExact(true))).hasCount(0);
        String projection = semanticProjection(first);
        error.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Dismiss message")).click();
        assertThat(error).hasCount(0);
        awaitSemanticProjection(page, 0, projection);
        assertNothingWentWrongInTheBrowser();
    }

    private void awaitAutomaticLink(int steps, String variant) {
        awaitAutomaticLink(page, steps, variant);
    }

    private void awaitAutomaticLink(Page document, int steps, String variant) {
        var expected = new HashMap<String, Object>();
        expected.put("steps", steps);
        if (variant != null) expected.put("variant", variant);
        document.waitForCondition(() -> Boolean.TRUE.equals(document.evaluate("""
                async expected => {
                    const prefix = '#reaction-view=d1.', hash = location.hash;
                    if (!hash.startsWith(prefix)) return false;
                    try {
                        const binary = atob(hash.slice(prefix.length).replaceAll('-', '+').replaceAll('_', '/'));
                        const bytes = Uint8Array.from(binary, c => c.charCodeAt(0));
                        const stream = new Blob([bytes]).stream().pipeThrough(new DecompressionStream('deflate-raw'));
                        const state = JSON.parse(await new Response(stream).text());
                        return state.v === 2 && state.s.length === expected.steps
                            && (!('variant' in expected) || state.r[state.w].targets[0].identity.message[1] === expected.variant);
                    } catch { return false; }
                }
                """, expected)));
        String current = (String) document.evaluate("location.href");
        document.waitForURL(address -> address.equals(current));
    }

    @Test
    void invalidLinksAreReportedOnceAndStaleLinksOnlyInTheirMessageViewer() {
        open("/" + MESSAGE_REACTIONS_ROUTE + "/");
        showReactionViewer(0);
        showReactionViewer(1);
        var viewers = page.locator("section[aria-label='Reaction chains']");
        String initial = semanticProjection(viewers.first());
        String link = sharedLink(viewers.first());
        String stale = (String) page.evaluate("""
                async link => {
                    const url = new URL(link), token = url.hash.split('d1.')[1];
                    const bytes = Uint8Array.from(atob(token.replaceAll('-', '+').replaceAll('_', '/')), c => c.charCodeAt(0));
                    const stream = new Blob([bytes]).stream().pipeThrough(new DecompressionStream('deflate-raw'));
                    const state = JSON.parse(await new Response(stream).text());
                    state.c[1] = 'missing-environment';
                    const compressed = new Blob([JSON.stringify(state)]).stream().pipeThrough(new CompressionStream('deflate-raw'));
                    const result = new Uint8Array(await new Response(compressed).arrayBuffer());
                    url.hash = '#reaction-view=d1.' + btoa(Array.from(result, byte => String.fromCharCode(byte)).join(''))
                        .replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '');
                    return url.href;
                }
                """, link);
        page.navigate(stale);
        showReactionViewer(0);
        showReactionViewer(1);
        assertThat(viewers.first().getByText("This view cannot be restored on the current graph.")).isVisible();
        assertThat(viewers.nth(1).getByText("This view cannot be restored on the current graph.")).hasCount(0);
        var error = viewers.first().getByRole(AriaRole.STATUS)
                .filter(new Locator.FilterOptions().setHasText("This view cannot be restored on the current graph."));
        Assertions.assertThat(error.evaluate("""
                el => {
                    const style = getComputedStyle(el), probe = document.createElement('span');
                    probe.style.color = 'var(--ifm-color-danger)';
                    el.append(probe);
                    const danger = getComputedStyle(probe).color;
                    probe.remove();
                    return style.position === 'absolute' && style.color === danger && style.borderTopColor === danger;
                }
                """)).isEqualTo(true);

        // A truncated link no viewer can claim is reported once; the ordinary entry and the page stay usable.
        page.navigate(link.substring(0, link.length() - 8));
        showReactionViewer(0);
        showReactionViewer(1);
        assertThat(page.getByText("This view cannot be restored on the current graph.",
                new Page.GetByTextOptions().setExact(true))).hasCount(1);
        assertThat(page.locator("article h1")).isVisible();
        awaitSemanticProjection(page, 0, initial);
        assertThat(viewers.first().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Back").setExact(true))).isDisabled();
        assertNothingWentWrongInTheBrowser();
    }

    private static final String SEMANTIC_PROJECTION = """
            cy => JSON.stringify(cy.elements().map(element => element.data()).sort((a, b) => a.id.localeCompare(b.id)))
            """;

    private Object presentationOf(Locator viewer) {
        return viewer.locator("div[aria-label^='Reaction graph.']").evaluate("""
                el => {
                    const cy = el._cyreg.cy;
                    return {zoom: cy.zoom(), pan: cy.pan(), width: cy.width(), height: cy.height(),
                        positions: cy.nodes(':childless').map(node => [node.id(), node.position()])};
                }
                """);
    }

    private void awaitPresentation(Page document, int index, Object expected, boolean positions) {
        document.waitForFunction("""
                args => {
                    const cy = document.querySelectorAll('section[aria-label="Reaction chains"] div[aria-label^="Reaction graph."]')[args.index]?._cyreg?.cy;
                    const before = args.expected, close = (a, b) => Math.abs(a - b) < .001;
                    if (!cy || !close(cy.zoom(), before.zoom)) return false;
                    if (args.positions) {
                        return close(cy.pan('x'), before.pan.x) && close(cy.pan('y'), before.pan.y)
                            && before.positions.every(([id, point]) => {
                                const node = cy.getElementById(id);
                                return node.length && close(node.position('x'), point.x) && close(node.position('y'), point.y);
                            });
                    }
                    const centre = {x: (cy.width() / 2 - cy.pan('x')) / cy.zoom(),
                        y: (cy.height() / 2 - cy.pan('y')) / cy.zoom()};
                    return close(centre.x, (before.width / 2 - before.pan.x) / before.zoom)
                        && close(centre.y, (before.height / 2 - before.pan.y) / before.zoom);
                }
                """, Map.of("index", index, "expected", expected, "positions", positions));
    }

    private String semanticProjection(Locator viewer) {
        return (String) viewer.locator("div[aria-label^='Reaction graph.']")
                .evaluate("element => (" + SEMANTIC_PROJECTION + ")(element._cyreg.cy)");
    }

    private void awaitSemanticProjection(Page document, int index, String expected) {
        String projectionAt = """
                index => {
                    const viewer = document.querySelectorAll('section[aria-label="Reaction chains"]')[index];
                    const cy = viewer?.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    return cy && !cy.destroyed() ? (""" + SEMANTIC_PROJECTION + ")(cy) : null; }";
        try {
            document.waitForFunction("args => (" + projectionAt + ")(args.index) === args.expected",
                    Map.of("index", index, "expected", expected));
        } catch (TimeoutError error) {
            Assertions.assertThat(document.evaluate(projectionAt, index))
                    .as("Viewer %s semantic projection (null if not rendered)", index).isEqualTo(expected);
            throw error;
        }
    }

    private void assertGraphFitted(Locator viewer) {
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        Assertions.assertThat(canvas.evaluate("""
                element => {
                    const cy = element._cyreg.cy, box = cy.elements().renderedBoundingBox();
                    return cy.zoom() <= 1 && box.x1 >= 0 && box.y1 >= 0
                        && box.x2 <= cy.width() && box.y2 <= cy.height();
                }
                """)).isEqualTo(true);
    }

    private void openReactionMenu(Locator viewer, String reaction) {
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        var id = (String) canvas.evaluate("""
                (element, reaction) => element._cyreg.cy.nodes('[kind="reaction"]')
                    .filter(node => JSON.parse(node.id())[1] === reaction).first().id()
                """, reaction);
        clickGraphNode(viewer, id, true);
        assertThat(viewer.getByRole(AriaRole.MENU)).isVisible();
    }

    /** Tests about individual reaction nodes explicitly unfold the otherwise collapsed entry. */
    private void showExpandedReactionViewer(int index) {
        showReactionViewer(index);
        var viewer = page.locator("section[aria-label='Reaction chains']").nth(index);
        @SuppressWarnings("unchecked")
        var groups = (List<String>) viewer.locator("div[aria-label^='Reaction graph.']").evaluate(
                "element => element._cyreg.cy.nodes('[kind=\"group\"]').map(group => group.id())");
        groups.forEach(group -> expandGroup(viewer, group));
    }

    private String showGroupContaining(int index, String reaction) {
        showReactionViewer(index);
        var viewer = page.locator("section[aria-label='Reaction chains']").nth(index);
        String group = groupOfReaction(viewer, reaction);
        expandGroup(viewer, group);
        return group;
    }

    private void expandGroup(Locator viewer, String group) {
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        String expanded = "(el, id) => el._cyreg.cy.getElementById(id).children('[kind=\"reaction\"]').length > 0";
        if (Boolean.TRUE.equals(canvas.evaluate(expanded, group))) return;
        openGroupMenu(viewer, group);
        menuAction(viewer, "Expand group");
        page.waitForCondition(() -> Boolean.TRUE.equals(canvas.evaluate(expanded, group)));
    }

    private String groupOfReaction(Locator viewer, String reaction) {
        return (String) viewer.locator("div[aria-label^='Reaction graph.']").evaluate("""
                (element, reaction) => {
                    const cy = element._cyreg.cy;
                    const member = cy.nodes('[kind="reaction"]').filter(node => JSON.parse(node.id())[1] === reaction).first();
                    if (member.length) return member.parent().id();
                    return cy.nodes('[kind="marker"]').filter(node => node.data('restore')
                        ?.some(id => JSON.parse(id)[1] === reaction)).first().parent().id();
                }
                """, reaction);
    }

    /**
     * Right-clicks a collapsed group's marker, or an uncovered interior point of an expanded group.
     * The marker provides a stable target even where a cycle crosses the group's narrow header. The renderer
     * maps its context menu to the parent group. Check the actual click target, not only that a menu appeared.
     */
    private void openGroupMenu(Locator viewer, String group) {
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        var canvas = viewer.locator("div[aria-label^='Reaction graph.']");
        String clicked = null;
        Map<?, ?> position = null;
        for (int attempt = 0; attempt < 2 && !group.equals(clicked); attempt++) {
            if (clicked != null && !clicked.isEmpty()) {
                page.keyboard().press("Escape");
            }
            // Finish scrolling before resolving the renderer's click coordinates.
            canvas.scrollIntoViewIfNeeded();
            position = (Map<?, ?>) canvas.evaluate("""
                    async (element, id) => {
                        await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
                        const cy = element._cyreg.cy, group = cy.getElementById(id), box = group.boundingBox({includeLabels: false});
                        const marker = group.children('[kind="marker"]').first();
                        const point = (x, y) => {
                            delete element.dataset.clickedNode;
                            cy.one('cxttap', 'node', event => {
                                const target = event.target;
                                element.dataset.clickedNode = target.data('kind') === 'marker'
                                    ? target.parent().id() : target.id();
                            });
                            return {x: x * cy.zoom() + cy.pan().x, y: y * cy.zoom() + cy.pan().y};
                        };
                        if (marker.length) return point(marker.position('x'), marker.position('y'));
                        const answersFor = (x, y) => cy.renderer().findNearestElement(x, y, true, false)?.same(group);
                        for (let y = box.y1 + 2; y < box.y2; y += 2) {
                            for (const x of [(box.x1 + box.x2) / 2, box.x1 + 4, box.x2 - 4]) {
                                if (answersFor(x, y)) return point(x, y);
                            }
                        }
                        return null;
                    }
                    """, group);
            Assertions.assertThat(position).as("A point of the group %s that is not covered", group)
                    .isNotNull();
            canvas.click(new Locator.ClickOptions().setButton(MouseButton.RIGHT)
                    .setPosition(((Number) position.get("x")).doubleValue(), ((Number) position.get("y")).doubleValue()));
            try {
                page.waitForCondition(() -> canvas.getAttribute("data-clicked-node") != null,
                        new Page.WaitForConditionOptions().setTimeout(2_000));
            } catch (TimeoutError missed) {
                // The click reached no node at all; the next attempt resolves the point again.
            }
            clicked = canvas.getAttribute("data-clicked-node");
            if (clicked == null) {
                clicked = "";
            }
        }
        Assertions.assertThat(clicked).as("The node right-clicked at %s", position).isEqualTo(group);
        assertThat(viewer.getByRole(AriaRole.MENU)).isVisible();
    }

    private void awaitGroupMembers(String group, int count) {
        page.waitForFunction("""
                args => {
                    const cy = document.querySelector('section[aria-label="Reaction chains"] div[aria-label^="Reaction graph."]')?._cyreg?.cy;
                    return cy && cy.getElementById(args.group).length === 1 && cy.getElementById(args.group).children('[kind="reaction"]').length === args.count;
                }
                """, Map.of("group", group, "count", count));
    }

    @Test
    void unavailableGraphsLeaveTheDocumentationUsable() {
        var sameSiteMarker = new AtomicBoolean(false);
        String mainEnvironment = environments().stream().filter(SiteEnvironment::main).findFirst().orElseThrow().id();
        String marker = "{\"formatVersion\":1,\"site\":\"" + Site.DEFAULT_SITE + "\",\"environment\":\""
                + mainEnvironment + "\",\"available\":false}";
        page.route("**/reaction-graph.json", route -> route.fulfill(new FulfillOptions()
                .setContentType("application/json").setBody(sameSiteMarker.get() ? marker : "{\"available\":false}")));
        open("/" + SYSTEM_REACTIONS_ROUTE + "/");
        assertThat(page.getByText("Reaction graph currently unavailable", new Page.GetByTextOptions().setExact(true))).isVisible();
        assertThat(page.locator("article table").first()).isVisible();
        assertThat(page.locator(".jeapReactionTableFallback")).isVisible();
        assertThat(page.locator("table[data-reaction-table='live']")).hasCount(0);
        // The Explorer tells a site's own marker of a missing import apart from a failure.
        sameSiteMarker.set(true);
        open("/reactions/");
        assertThat(page.getByText("No reaction data has been published for this environment yet.",
                new Page.GetByTextOptions().setExact(true))).isVisible();
        assertThat(page.locator("canvas")).hasCount(0);
        assertNothingWentWrongInTheBrowser();
    }

    @Test
    void withoutJavaScriptTheStaticReactionTableRemainsReadable() {
        try (var noScript = context.browser().newContext(new Browser.NewContextOptions()
                .setJavaScriptEnabled(false))) {
            var document = noScript.newPage();
            document.navigate(url("/" + SYSTEM_REACTIONS_ROUTE + "/"));
            assertThat(document.locator(".jeapReactionTableFallback table")).isVisible();
            assertThat(document.locator(".jeapReactionTableFallback table")).containsText(REACTING_COMPONENT);
            assertThat(document.locator("table[data-reaction-table='live']")).hasCount(0);
        }
    }
}
