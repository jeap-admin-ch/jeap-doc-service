package ch.admin.bit.jeap.doc.web.site.browser;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ColorScheme;
import com.microsoft.playwright.options.MouseButton;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** What the viewer remembers: its history, shared links, the minimap and the explorer. */
class ReactionViewerStateBrowserIT extends SiteBrowserTestBase {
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
        // Dismissed, it stays away: the automatic updates of the expansion's animation fail the same way.
        assertThat(error).hasCount(0);
        awaitSemanticProjection(page, 0, projection);
        // An explicit share still says why there is no link.
        first.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Share link").setExact(true)).click();
        assertThat(error).isVisible();
        assertNothingWentWrongInTheBrowser();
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
}
