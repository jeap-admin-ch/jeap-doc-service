package ch.admin.bit.jeap.doc.web.site.browser;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Sorting and filtering the tables of a page, done by {@code src/clientModules/tableControls.js} in the site
 * template. Every table gets sort buttons; one with more than 15 rows also gets a filter.
 */
class TableControlsBrowserIT extends SiteBrowserTestBase {

    private Locator relations() {
        return page.locator("article table").nth(0);
    }

    private Locator reactions() {
        return page.locator("article table").nth(1);
    }

    /** Above the box the table scrolls in, where a page wraps it in one, and right above it otherwise. */
    private Locator filterOf(Locator table) {
        return table.locator("xpath=(parent::div[contains(@class, 'tableScroll')]/preceding-sibling::*[1]"
                             + " | preceding-sibling::*[1])[contains(@class, 'jeapTableFilter')]");
    }

    private static List<String> column(Locator table, int column) {
        return table.locator("tbody tr:not([hidden])").all().stream()
                .map(row -> row.locator("td").nth(column).innerText().trim())
                .toList();
    }

    /**
     * Every header gets a sort button that cycles ascending, descending and as written; a column of numbers is
     * right-aligned and sorted by its value, as text 987 would come after 2'150. Only the long table gets a
     * filter. It keeps the rows with every word and marks them, inside a link where the match is; it says when
     * nothing matches, without reading the query as markup; and sorting keeps both the filter and that message
     * last. Escape and the clear button show every row again, exactly as before.
     * <p>
     * A table with merged cells gets nothing: sorting one sub-row would tear it from its version.
     */
    @Test
    void theFilter_keepsTheRowsWithEveryWord_andMarksThem() {
        open("/" + TABLES_ROUTE + "/");
        Locator input = filterOf(relations()).locator("input");
        Locator clear = filterOf(relations()).locator("button.jeapTableFilterClear");

        assertThat(relations().locator("thead th button.jeapTableSort")).hasCount(5);
        assertThat(relations().locator("thead th").nth(0).locator("button"))
                .hasAttribute("aria-label", "Sort by From");
        assertThat(reactions().locator("thead th button.jeapTableSort")).hasCount(3);
        assertThat(filterOf(relations())).hasCount(1);
        assertThat(input).hasAttribute("placeholder", "Filter " + RELATIONS + " rows");
        assertThat(filterOf(relations()).locator(".jeapTableFilterCount")).hasText(RELATIONS + " rows");
        assertThat(filterOf(reactions())).hasCount(0);
        assertThat(page.locator("article .jeapTableFilter")).hasCount(1);
        assertThat(clear).isHidden();

        Locator numbers = reactions().locator("thead th").nth(2);
        assertThat(numbers).hasClass(Pattern.compile("jeapTableNumeric"));
        assertThat(reactions().locator("tbody td.jeapTableNumeric")).hasCount(TIMES_OBSERVED.size());
        assertThat((String) reactions().locator("tbody td").nth(2)
                .evaluate("cell => getComputedStyle(cell).textAlign")).isEqualTo("right");
        assertThat(reactions().locator("thead th.jeapTableNumeric")).hasCount(1);
        numbers.locator("button").click();
        numbers.locator("button").click();
        assertThat(column(reactions(), 2)).containsExactly("12'408", "2'150", "987", "96", "31", "4");

        Locator header = relations().locator("thead th").nth(2);
        List<String> written = column(relations(), 2);
        Locator linkedRow = relations().locator("tbody tr:has(a[href='#" + WIDE_CALLERS.getFirst() + "'])");
        String from = linkedRow.locator("td").nth(0).innerText().trim();
        String type = linkedRow.locator("td").nth(2).innerText().trim();
        header.locator("button").click();
        assertThat(header).hasAttribute("aria-sort", "ascending");
        assertThat(column(relations(), 2)).isSortedAccordingTo(String.CASE_INSENSITIVE_ORDER);
        // The rows move whole, so a link stays in the row it was written in.
        assertThat(linkedRow.locator("td").nth(0)).hasText(from);
        assertThat(linkedRow.locator("td").nth(2)).hasText(type);
        header.locator("button").click();
        assertThat(header).hasAttribute("aria-sort", "descending");
        assertThat(column(relations(), 2)).isSortedAccordingTo(String.CASE_INSENSITIVE_ORDER.reversed());
        header.locator("button").click();
        assertThat(header).not().hasAttribute("aria-sort", Pattern.compile(".*"));
        assertThat(column(relations(), 2)).isEqualTo(written);

        String unfiltered = relations().locator("tbody").innerHTML();
        input.fill("orders PUBLISHES");
        Locator shown = relations().locator("tbody tr:not([hidden])");
        int count = shown.count();
        assertThat(count).isPositive().isLessThan(RELATIONS);
        for (Locator row : shown.all()) {
            assertThat(row.innerText().toLowerCase()).contains("orders", "publishes");
        }
        assertThat(filterOf(relations()).locator(".jeapTableFilterCount")).hasText(count + " of " + RELATIONS + " rows");
        assertThat(shown.first().locator("mark.jeapTableMark").first()).isVisible();
        assertThat(relations().locator("tbody tr[hidden] mark")).hasCount(0);
        // A match inside a link stays inside the link.
        Locator link = relations().locator("tbody tr:not([hidden]) td:first-child a:has(mark)").first();
        assertThat(link).hasAttribute("href", Pattern.compile("#"));
        assertThat(clear).isVisible();
        clear.click();
        assertThat(input).isFocused();
        assertThat(clear).isHidden();
        assertThat(relations().locator("mark")).hasCount(0);
        // Both sides without the hidden attributes: a row the filter hid, and the rest of a collapsed cell,
        // which carries one before the filter runs as well.
        assertThat(relations().locator("tbody").innerHTML().replace(" hidden=\"\"", ""))
                .isEqualTo(unfiltered.replace(" hidden=\"\"", ""));

        input.fill("calls");
        int calls = relations().locator("tbody tr:not([hidden])").count();
        relations().locator("thead th").nth(0).locator("button").click();
        assertThat(relations().locator("tbody tr:not([hidden])")).hasCount(calls);
        assertThat(column(relations(), 0)).isSortedAccordingTo(String.CASE_INSENSITIVE_ORDER);

        input.fill("<b>nothing</b>");
        assertThat(relations().locator("tbody tr:not([hidden]):not(.jeapTableEmpty)")).hasCount(0);
        Locator empty = relations().locator("tbody tr.jeapTableEmpty");
        assertThat(empty).hasText("No row contains “<b>nothing</b>”.");
        assertThat(empty.locator("b")).hasCount(0);
        assertThat(filterOf(relations()).locator(".jeapTableFilterCount")).hasText("0 of " + RELATIONS + " rows");
        relations().locator("thead th").nth(0).locator("button").click();
        assertThat(relations().locator("tbody tr").last()).hasClass("jeapTableEmpty");
        input.press("Escape");
        assertThat(input).hasValue("");
        assertThat(relations().locator("tbody tr.jeapTableEmpty")).hasCount(0);
        assertThat(relations().locator("tbody tr:not([hidden])")).hasCount(RELATIONS);
        assertThat(filterOf(relations()).locator(".jeapTableFilterCount")).hasText(RELATIONS + " rows");
        assertNothingWentWrongInTheBrowser();

        open("/" + MESSAGE_REACTIONS_ROUTE + "/");
        Locator versions = page.locator("article table.groupedTable");
        assertThat(versions).hasCount(1);
        assertThat(versions.locator("button.jeapTableSort")).hasCount(0);
        assertThat(page.locator("article .jeapTableFilter")).hasCount(0);
        assertThat(versions).not().hasAttribute("data-jeap-doc-table-controls", "true");
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * Docusaurus calls the client modules again on a route update; a table must not get a second set. The rows
     * were rendered by React and moved by the module, so rendering the page again in another colour mode must
     * not undo the sort or the filter - and navigating away and back shows the table as written, with one
     * filter.
     */
    @Test
    void aRouteUpdateOnThePage_keepsTheSortAndAddsNothing() {
        open("/" + TABLES_ROUTE + "/");
        List<String> written = column(relations(), 0);
        relations().locator("thead th").nth(1).locator("button").click();
        List<String> sorted = column(relations(), 1);
        String before = page.url();

        relations().locator("tbody a").first().click();
        page.waitForURL(url -> !url.equals(before));

        assertThat(page.locator("article .jeapTableFilter")).hasCount(1);
        assertThat(relations().locator("thead th").nth(0).locator("button")).hasCount(1);
        assertThat(relations().locator("thead th").nth(1)).hasAttribute("aria-sort", "ascending");
        assertThat(column(relations(), 1)).isEqualTo(sorted);

        relations().locator("thead th").nth(3).locator("button").click();
        filterOf(relations()).locator("input").fill("publishes");
        List<String> shown = column(relations(), 3);
        int hidden = relations().locator("tbody tr[hidden]").count();

        page.getByLabel("Switch between dark and light mode", new Page.GetByLabelOptions().setExact(false)).click();
        assertThat(page.locator("html")).hasAttribute("data-theme", "light");

        assertThat(page.locator("article .jeapTableFilter")).hasCount(1);
        assertThat(filterOf(relations()).locator("input")).hasValue("publishes");
        assertThat(relations().locator("tbody tr[hidden]")).hasCount(hidden);
        assertThat(column(relations(), 3)).isEqualTo(shown);

        page.getByText("The page with folds").click();
        page.waitForURL(url -> url.endsWith("/" + FOLD_ROUTE + "/"));
        // The router changes the URL before React replaces the page. Going back sooner can cancel
        // that replacement and leave the original, still sorted table mounted.
        assertThat(page.locator("article h1")).hasText("Folds");
        page.goBack();
        // Back to the anchor the route update above went to.
        page.waitForURL(url -> url.contains("/" + TABLES_ROUTE + "/#"));
        assertThat(page.locator("article h1")).hasText("Tables");

        assertThat(page.locator("article .jeapTableFilter")).hasCount(1);
        assertThat(filterOf(relations()).locator("input")).hasValue("");
        assertThat(relations().locator("thead th[aria-sort]")).hasCount(0);
        assertThat(relations().locator("tbody tr:not([hidden])")).hasCount(RELATIONS);
        assertThat(column(relations(), 0)).isEqualTo(written);
        assertThat(relations().locator("thead th").nth(0).locator("button.jeapTableSort")).hasCount(1);
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * <b>A long cell shows its first three and a chip.</b> The cell stays complete in the page - the filter
     * and the search index read it whole - and the reader opens the rest where they want it. Filtering for a
     * name the chip hides opens that cell, or the reader sees a row and not what they typed.
     * <p>
     * A cell of prose is not collapsed however many commas it has, and a bullet list in a cell is a real list:
     * its items are {@code li} elements under the first line, the directive is not left on the page as text,
     * and markup in an item is shown as the text it is.
     * <p>
     * <b>And a page of wide tables reads as one.</b> A table of long endpoints in code stays inside the article:
     * code in a cell breaks, and what is still too wide scrolls in its own box. There is no column of contents
     * beside the article for it to run into; the contents slide in from the right on demand.
     */
    @Test
    void aCellOfManyCounterparts_showsThreeAndAChipThatOpensTheRest() {
        open("/" + TABLES_ROUTE + "/");
        Locator cell = relations().locator("tbody tr").first().locator("td").nth(4);
        Locator chip = cell.locator("button.jeapCellMore");

        assertThat(chip).hasText("+2 more");
        assertThat(chip).hasAttribute("aria-expanded", "false");
        // The pact above the line belongs to its caller: it is part of that item, not an item of its own.
        assertThat(cell.locator("sup a")).hasText("pact");
        assertThat(cell.locator(".jeapCellRest")).isHidden();
        assertThat(cell.getByText(WIDE_CALLERS.get(2), new Locator.GetByTextOptions().setExact(true)))
                .isVisible();

        chip.click();
        assertThat(chip).hasText("show fewer");
        assertThat(chip).hasAttribute("aria-expanded", "true");
        assertThat(cell.locator("a[href='#" + WIDE_CALLERS.getLast() + "']")).isVisible();
        chip.click();
        assertThat(chip).hasText("+2 more");
        assertThat(cell.locator(".jeapCellRest")).isHidden();

        Locator input = filterOf(relations()).locator("input");
        input.fill(WIDE_CALLERS.getLast());
        assertThat(relations().locator("tbody tr:not([hidden])")).hasCount(1);
        Locator marked = cell.locator(".jeapCellRest mark.jeapTableMark");
        assertThat(marked).hasCount(1);
        assertThat(marked).isVisible();
        assertThat(chip).hasText("show fewer");
        input.press("Escape");
        assertThat(cell.locator(".jeapCellRest")).isHidden();
        assertThat(chip).hasText("+2 more");

        Locator descriptions = page.locator("article table").nth(2);
        assertThat(descriptions.locator("tbody td").nth(1)).hasText(PROSE_DESCRIPTION);
        assertThat(descriptions.locator("button.jeapCellMore")).hasCount(0);
        assertThat(page.locator("article button.jeapCellMore").count())
                .describedAs("the one cell on this page that is a list of counterparts")
                .isEqualTo(1);

        Locator list = page.locator("article table").nth(3).locator("tbody td").nth(1);
        assertThat(list.locator("ul > li")).hasCount(RULE_RESULT_ITEMS.size());
        assertThat(list.locator("ul > li").first()).hasText(RULE_RESULT_ITEMS.getFirst());
        assertThat(list.locator("ul > li").last()).hasText("<b>not bold</b>");
        assertThat(list.locator("b")).hasCount(0);
        assertThat(list).not().containsText(":list");
        assertThat(list).not().containsText(":item");
        assertThat(list).containsText(RULE_RESULT_FIRST_LINE);

        Locator endpoints = page.locator("article table").nth(4);
        assertThat(endpoints.locator("tbody td").last()).containsText("/services/OrderConfirmationService/v1");
        assertThat(endpoints.locator("xpath=parent::div")).hasClass("tableScroll");
        assertThat((Boolean) endpoints.evaluate("table => {"
                        + " const article = table.closest('article').getBoundingClientRect();"
                        + " const box = table.parentElement.getBoundingClientRect();"
                        + " return box.right <= article.right + 1"
                        + " && table.getBoundingClientRect().right <= article.right + 1; }"))
                .describedAs("the table of endpoints stays inside the article").isTrue();

        assertThat(page.locator(".theme-doc-toc-desktop")).hasCount(0);
        Locator toggle = page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("On this page"));
        Locator contents = page.locator("nav[data-jeap-page-contents]");
        assertThat(toggle).hasAttribute("aria-expanded", "false");
        assertThat(contents).isHidden();
        toggle.click();
        assertThat(contents).hasAttribute("data-jeap-page-contents", "open");
        assertThat(contents.locator("a[href='#endpoints']")).isVisible();
        page.keyboard().press("Escape");
        assertThat(contents).isHidden();
        assertThat(toggle).isFocused();
        // A click outside it closes it, and so does the keyboard leaving it, through its tab as well.
        toggle.click();
        page.locator("article h1").click();
        assertThat(contents).isHidden();
        toggle.click();
        assertThat(contents.locator("button")).isFocused();
        page.keyboard().press("Shift+Tab");
        assertThat(toggle).isFocused();
        assertThat(contents).hasAttribute("data-jeap-page-contents", "open");
        page.keyboard().press("Shift+Tab");
        assertThat(contents).isHidden();
        toggle.click();
        contents.locator("a[href='#endpoints']").click();
        assertThat(contents).isHidden();
        page.waitForURL(url -> url.endsWith("#endpoints"));
        // The keyboard goes where the reader went, not back to the top of the page with the hidden link.
        assertThat(page.locator("h2#endpoints")).isFocused();
        assertNothingWentWrongInTheBrowser();
    }
}
