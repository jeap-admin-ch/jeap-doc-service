package ch.admin.bit.jeap.doc.web.site.browser;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.AriaRole;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** The zoom limit and the automatic fit in graphs larger than the viewport. */
class ReactionViewerZoomBrowserIT extends SiteBrowserTestBase {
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
        canvas.evaluate("el => { el._cyreg.cy.zoom(0.05); }");
        Assertions.assertThat(canvas.evaluate("el => el._cyreg.cy.minZoom()")).isEqualTo(0.03);
        wheelOverGraph(canvas, 500);
        page.waitForFunction("""
                () => {
                    const zoom = document.querySelector('div[aria-label^="Reaction graph."]')?._cyreg?.cy.zoom();
                    return zoom >= 0.03 && zoom < 0.05;
                }
                """);
        canvas.evaluate("el => { el._cyreg.cy.zoom(0.03); }");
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
        canvas.evaluate("el => { el._cyreg.cy.zoom(3); }");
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
}
