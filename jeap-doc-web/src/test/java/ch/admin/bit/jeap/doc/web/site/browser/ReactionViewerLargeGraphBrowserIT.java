package ch.admin.bit.jeap.doc.web.site.browser;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.AriaRole;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** Expanding, searching and locating in graphs larger than the viewport. */
class ReactionViewerLargeGraphBrowserIT extends SiteBrowserTestBase {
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
}
