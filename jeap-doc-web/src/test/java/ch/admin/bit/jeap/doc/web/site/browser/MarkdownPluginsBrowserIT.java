package ch.admin.bit.jeap.doc.web.site.browser;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the site template's remark plugins build, as a reader's browser shows it: raw HTML that stays text, a fold
 * that draws its diagram when it is opened, and the versions of a message as a grouped table.
 * <p>
 * Which nodes each plugin builds, and that the escape runs before the others, is {@code markdown-plugins.test.mjs}
 * in {@code jeap-doc-site}. What only a browser says is whether an uploaded script runs, whether a diagram is
 * drawn inside a fold, and how a table lays out.
 */
class MarkdownPluginsBrowserIT extends SiteBrowserTestBase {

    /** Where the uploaded page carrying the tags is served - chapter 2 of the system nothing generates. */
    private static final String RAW_HTML_ROUTE = "systems/" + DOCUMENTED_SYSTEM + "/system-architecture/constraints/"
                                                 + UploadedDocumentation.RAW_HTML_PAGE + "/";

    /**
     * Raw HTML in an uploaded page is shown as text and never applied.
     * <p>
     * The site's policy allows inline script (`'unsafe-inline'`), because the colour mode needs it - so what keeps
     * an uploaded {@code <script>} from running is that it never becomes markup in the first place. That happens
     * in the site template ({@code plugins/remark-escape-raw-html}), and <b>only a browser says whether it
     * worked</b>: a build with the plugin and a build without it both succeed, and both write a page.
     * <p>
     * A frame is what an uploaded page would reach for to put something else inside the documentation - the
     * service's own pages included. A team may fold part of a page too, and the summary is text like any other
     * raw HTML. And escaping raw HTML must not cost the Markdown a team actually writes: the admonition and the
     * diagram are the two constructs that look like markup and are not.
     */
    @Test
    void anUploadedPage_showsItsRawHtmlAsTextAndAppliesNoneOfIt() {
        Response response = open("/" + RAW_HTML_ROUTE);

        assertThat(response.status()).isEqualTo(200);
        PlaywrightAssertions.assertThat(page.getByText("<script>window.MARKER_SCRIPT = 1</script>"))
                .isVisible();
        assertThat(page.evaluate("() => window.MARKER_SCRIPT"))
                .describedAs("the uploaded script must not have run").isNull();

        PlaywrightAssertions.assertThat(page.getByText("<style>body { outline: 7px solid red }</style>"))
                .isVisible();
        assertThat(page.evaluate("() => getComputedStyle(document.body).outlineWidth"))
                .describedAs("the uploaded style must not have been applied").isNotEqualTo("7px");

        PlaywrightAssertions.assertThat(page.getByText("<iframe id=\"injected-frame\" src=\"/\"></iframe>"))
                .isVisible();
        assertThat(page.locator("#injected-frame").count())
                .describedAs("the uploaded iframe must not be in the page").isZero();

        Locator fold = page.locator("article details");
        PlaywrightAssertions.assertThat(fold.locator("summary")).hasText("Uploaded <b>fold</b>");
        PlaywrightAssertions.assertThat(page.getByText("Folded by the team.")).not().isVisible();
        fold.locator("summary").click();
        PlaywrightAssertions.assertThat(page.getByText("Folded by the team.")).isVisible();
        assertThat(fold.locator("b").count()).isZero();

        PlaywrightAssertions.assertThat(page.locator(".theme-admonition")).isVisible();
        PlaywrightAssertions.assertThat(page.getByText("An admonition still renders.")).isVisible();
        Locator diagram = page.locator("[data-plantuml-diagram] svg:has(text)").first();
        PlaywrightAssertions.assertThat(diagram).isVisible();
        assertThat(pageErrors).isEmpty();
    }

    /**
     * A fold as the generator writes one: closed when the page loads, open on a click, and a diagram inside it
     * drawn when it is opened - the diagram plugin draws when a diagram comes into view. Its summary is text.
     */
    @Test
    void aFold_isClosedUntilClicked_andADiagramInItIsDrawnWhenItIsOpened() {
        open("/" + FOLD_ROUTE + "/");

        Locator code = foldNamed("Version 1.0.0");
        assertThat(code.getAttribute("open")).isNull();
        PlaywrightAssertions.assertThat(page.getByText("record FoldedKey")).not().isVisible();
        code.locator("summary").click();
        PlaywrightAssertions.assertThat(page.getByText("record FoldedKey")).isVisible();

        for (String name : new String[]{"PlantUML", "GraphViz"}) {
            Locator fold = foldNamed(name);
            fold.locator("summary").click();
            Locator drawn = fold.locator("[data-plantuml-diagram] svg:has(text)").first();
            PlaywrightAssertions.assertThat(drawn).isVisible();
            @SuppressWarnings("unchecked")
            Map<String, Object> box = (Map<String, Object>) drawn.evaluate(
                    "svg => { const r = svg.getBoundingClientRect(); return {width: r.width, height: r.height}; }");
            assertThat(((Number) box.get("width")).doubleValue()).describedAs(name).isPositive();
            assertThat(((Number) box.get("height")).doubleValue()).describedAs(name).isPositive();
        }

        PlaywrightAssertions.assertThat(page.getByText("<script>window.MARKER_FOLD = 1</script>")).isVisible();
        assertThat(page.evaluate("() => window.MARKER_FOLD")).isNull();
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * The versions of a message as a reader sees them: a row per version, a sub-row per schema, and each schema
     * folded in its cell. The table is built by the site from the generator's directive, on a page the real
     * template generated - so this is also what keeps the plugin in step with the syntax the generator writes.
     * <p>
     * No row stripes: a spanning cell would otherwise take the colour of whichever row it starts in. And the
     * table stays inside the page when a fold in it opens.
     */
    @Test
    void theVersionsOfAMessage_areAGroupedTableWhoseSchemasOpenWithinThePage() {
        open("/" + MESSAGE_REACTIONS_ROUTE + "/");
        Locator table = page.locator("article table.groupedTable");

        PlaywrightAssertions.assertThat(table.locator("thead th")).hasCount(3);
        PlaywrightAssertions.assertThat(table.locator("tbody tr")).hasCount(3);
        Locator firstVersion = table.locator("tbody tr").nth(0).locator("td");
        PlaywrightAssertions.assertThat(firstVersion).hasCount(3);
        PlaywrightAssertions.assertThat(firstVersion.nth(0)).hasText("1.0.0");
        PlaywrightAssertions.assertThat(firstVersion.nth(1)).hasText("Value");
        Locator secondVersion = table.locator("tbody tr").nth(1).locator("td");
        PlaywrightAssertions.assertThat(secondVersion.nth(0)).hasText("2.0.0");
        PlaywrightAssertions.assertThat(secondVersion.nth(0)).hasAttribute("rowspan", "2");
        PlaywrightAssertions.assertThat(secondVersion.nth(1)).hasText("Key");
        // The value row of 2.0.0 shares the version cell above it, and has no column more.
        PlaywrightAssertions.assertThat(table.locator("tbody tr").nth(2).locator("td")).hasCount(2);
        PlaywrightAssertions.assertThat(table.locator("tbody tr").nth(2))
                .containsText("Avro Schema Compatibility with Version 1.0.0: BACKWARD");

        assertThat(background(secondVersion.nth(0))).isEqualTo(background(firstVersion.nth(0)));

        Locator cell = table.locator("tbody tr").nth(2).locator("td").last();
        PlaywrightAssertions.assertThat(cell.locator(":scope > *").first())
                .hasAttribute("class", Pattern.compile("details"));
        PlaywrightAssertions.assertThat(cell.getByText("aFieldWithAVeryLongName")).not().isVisible();
        cell.locator("details").locator("summary").click();
        PlaywrightAssertions.assertThat(cell.getByText("aFieldWithAVeryLongName")).isVisible();
        assertThat(width(table)).describedAs("the table stays inside the page when a fold opens")
                .isLessThanOrEqualTo(width(page.locator("article")) + 1);
        assertNothingWentWrongInTheBrowser();
    }

    private Locator foldNamed(String summary) {
        return page.locator("article details").filter(new Locator.FilterOptions()
                .setHas(page.locator("summary", new Page.LocatorOptions().setHasText(summary))));
    }

    private static String background(Locator cell) {
        return (String) cell.evaluate("element => getComputedStyle(element).backgroundColor");
    }

    private static double width(Locator element) {
        return ((Number) element.evaluate("element => element.getBoundingClientRect().width")).doubleValue();
    }
}
