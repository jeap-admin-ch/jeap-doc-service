package ch.admin.bit.jeap.doc.web.site.browser;

import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route.FulfillOptions;
import com.microsoft.playwright.options.AriaRole;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.http.HttpClient;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** The reaction pages, their navigation, links, toolbar and exports. */
class ReactionViewerPagesBrowserIT extends SiteBrowserTestBase {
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
        // The page writes links only for its own message; what its viewer reaches by exploring uses the catalog.
        String dispatchGroup = groupOfReaction(viewer, String.valueOf(REACTION_ID));
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        clickGraphNode(viewer, "actions:" + dispatchGroup, false);
        openInterfaceMenu(viewer, "ShippingDispatchedEvent (Topic unknown)");
        assertThat(viewer.getByRole(AriaRole.MENUITEM, new Locator.GetByRoleOptions()
                .setName("Go to event documentation").setExact(true)))
                .hasAttribute("href", prefix + "/systems/" + REACTING_SYSTEM
                        + "/system-architecture/building-block-view/events/shipping-dispatched-event/");
        page.keyboard().press("Escape");
        // So is the component of another system that answers it.
        String consumers = (String) viewer.locator("div[aria-label^='Reaction graph.']").evaluate("""
                el => {
                    const cy = el._cyreg.cy;
                    const event = cy.nodes().filter(node => node.data('label') === 'ShippingDispatchedEvent (Topic unknown)').first();
                    return cy.nodes('[kind="marker"]').filter(node => node.data('direction') === 'outgoing'
                        && node.data('explore') && node.data('anchor') === event.id()).first().id();
                }
                """);
        viewer.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fit all")).click();
        clickGraphNode(viewer, consumers, false);
        page.waitForCondition(() -> groupOfReaction(viewer, String.valueOf(OTHER_REACTION_ID)) != null);
        openGroupMenu(viewer, groupOfReaction(viewer, String.valueOf(OTHER_REACTION_ID)));
        assertThat(viewer.getByRole(AriaRole.MENUITEM, new Locator.GetByRoleOptions()
                .setName("Go to component documentation").setExact(true)))
                .hasAttribute("href", prefix + "/" + COMPONENT_REACTIONS_ROUTE
                        .replace(REACTING_SYSTEM + "/", OTHER_SYSTEM + "/").replace(REACTING_COMPONENT, OTHER_COMPONENT) + "/");
        page.keyboard().press("Escape");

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
        canvas.evaluate("el => { el._cyreg.cy.nodes('[kind=\"message\"]').first().position('x', 100000); }");
        var downloads = new AtomicInteger();
        page.onDownload(ignored -> downloads.incrementAndGet());
        downloadButton.click();
        assertThat(viewer.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions()
                .setHasText("PNG konnte nicht erstellt werden"))).isVisible();
        assertThat(downloadButton).isEnabled();
        Assertions.assertThat(downloads.get()).isZero();
        assertNothingWentWrongInTheBrowser();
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
}
