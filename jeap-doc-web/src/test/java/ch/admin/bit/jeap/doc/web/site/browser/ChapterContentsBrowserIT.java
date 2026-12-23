package ch.admin.bit.jeap.doc.web.site.browser;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.ThrowingConsumer;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A chapter's landing page lists its own contents, read off the sidebar rather than written into the page - and
 * the navigation around the uploaded pages, groups and libraries of {@link SiteBrowserTestBase#DOCUMENTED_SYSTEM}.
 * <p>
 * The fixture is {@link SiteBrowserTestBase}'s own, unchanged: the glossary chapter of
 * {@link SiteBrowserTestBase#DOCUMENTED_SYSTEM} has nothing generated into it and two uploaded pages, its
 * constraints chapter mixes three uploaded pages with the uploaded microsite, and its introduction chapter has
 * the one page the service generates for a subject the architecture model does not hold. Between the three,
 * every kind of item - generated, uploaded, microsite - appears in a chapter's list at least once, each exactly
 * where {@code ChapterOrder} put it.
 * <p>
 * <b>Mostly read from the HTML the service serves, not from a browser.</b> The list, the sidebar and the pages
 * are rendered on the server, and which items they hold in which order is {@code ChapterOrder}'s and the
 * template's, unit-tested there. What only a browser shows is that the list hydrates and its links navigate.
 */
class ChapterContentsBrowserIT extends SiteBrowserTestBase {

    private static final String INTRO_ROUTE = "systems/" + DOCUMENTED_SYSTEM + "/system-architecture/intro";
    private static final String CONSTRAINTS_ROUTE =
            "systems/" + DOCUMENTED_SYSTEM + "/system-architecture/constraints";
    private static final String DECISIONS_ROUTE =
            "systems/" + DOCUMENTED_SYSTEM + "/system-architecture/architecture-decision-records";
    private static final String GROUP_ROUTE = DECISIONS_ROUTE + "/" + UploadedDocumentation.GROUP_FOLDER;
    private static final String BUILDING_BLOCKS_ROUTE =
            "systems/" + DOCUMENTED_SYSTEM + "/system-architecture/building-block-view";
    private static final String LIBRARIES_ROUTE = BUILDING_BLOCKS_ROUTE + "/libraries";
    private static final String UPLOADED_PAGE_ROUTE = DOCUMENTED_CHAPTER_ROUTE + "/zzz-first";

    /**
     * Sorted by title, the two uploaded pages of the building block view would come out the other way round, so
     * only the placement {@code sidebar_before: libraries} gives this order.
     */
    private static final List<String> PLACED_ORDER = List.of(UploadedDocumentation.PLACED_PAGE_TITLE,
            UploadedDocumentation.GENERATED_SIBLING_LABEL, UploadedDocumentation.FREE_PAGE_TITLE);

    private static final String BACKORDER_TITLE = "A " + UploadedDocumentation.GLOSSARY_WORD + " and what it is";

    @Autowired
    private MockMvc mockMvc;

    /** Each entry is a working link, to the page the sidebar names it for - not only text that looks like one. */
    @Test
    void anEntry_isALinkToItsOwnPage() {
        open("/" + DOCUMENTED_CHAPTER_ROUTE + "/");

        page.locator("h2").filter(new Locator.FilterOptions().setHasText("In this chapter"))
                .locator("xpath=following-sibling::ul[1]").locator("li a")
                .filter(new Locator.FilterOptions().setHasText(BACKORDER_TITLE)).click();

        PlaywrightAssertions.assertThat(page.locator("h1")).hasText(BACKORDER_TITLE);
        assertThat(page.url()).endsWith("/" + UPLOADED_PAGE_ROUTE + "/");
        assertNothingWentWrongInTheBrowser();
    }

    static Stream<Arguments> theServerRenderedPage() {
        return Stream.of(
                served("a chapter of only uploaded pages lists them by title, server-rendered",
                        DOCUMENTED_CHAPTER_ROUTE, html -> assertThat(labelsOf(chapterContents(html)))
                                .containsExactly(BACKORDER_TITLE, "Z is for the last word")),
                served("a chapter of uploaded pages and a microsite lists both kinds, the microsite's label first",
                        CONSTRAINTS_ROUTE, html -> assertThat(labelsOf(chapterContents(html)))
                                .containsExactly(UploadedDocumentation.MICROSITE_LABEL,
                                        "Raw HTML as it was uploaded", "Terms of the trade", "What was given")),
                served("a chapter of only the page generated for a subject the model does not hold lists it",
                        INTRO_ROUTE, html -> assertThat(labelsOf(chapterContents(html)))
                                .containsExactly("Not in the Architecture Model")),
                served("an uploaded page that hides its contents offers no tab, though it has headings to list",
                        CONSTRAINTS_ROUTE + "/given", html -> {
                            assertThat(html).contains(">The budget<", ">The deadline<");
                            assertThat(html).doesNotContain("data-jeap-page-contents", "On this page");
                        }),
                served("a page that is not a chapter's landing page carries no flag and shows no list",
                        UPLOADED_PAGE_ROUTE, html -> assertThat(html).doesNotContain("In this chapter")),
                served("an uploaded page is served in its chapter and says which repository it came from",
                        UPLOADED_PAGE_ROUTE, html -> {
                            assertThat(headingOf(html)).isEqualTo(BACKORDER_TITLE);
                            assertThat(textOf(html)).contains("Written by the team that owns this documentation.");
                            assertThat(textOf(provenanceOf(html))).contains("Uploaded",
                                    UploadedDocumentation.REPOSITORY, UploadedDocumentation.REVISION);
                        }),
                served("the sidebar orders a chapter's pages by title, though their file names say the opposite",
                        UPLOADED_PAGE_ROUTE, html -> assertThat(sidebarItemsOf(html, DOCUMENTED_CHAPTER_ROUTE))
                                .containsExactly(BACKORDER_TITLE, "Z is for the last word")),
                served("a chapter lists its group once, by its label, and the sidebar starts the group collapsed",
                        DECISIONS_ROUTE, html -> {
                            assertThat(labelsOf(chapterContents(html)))
                                    .containsExactly(UploadedDocumentation.GROUP_LABEL);
                            assertThat(sidebarCategoryTagOf(html, GROUP_ROUTE))
                                    .contains("menu__list-item--collapsed");
                        }),
                served("a group's own landing page lists its pages in title order, each linking into the group",
                        GROUP_ROUTE, html -> {
                            assertThat(headingOf(html)).isEqualTo(UploadedDocumentation.GROUP_LABEL);
                            List<Link> contents = chapterContents(html);
                            assertThat(labelsOf(contents)).containsExactly(UploadedDocumentation.GROUP_PAGE_ONE_TITLE,
                                    UploadedDocumentation.GROUP_PAGE_TWO_TITLE);
                            assertThat(contents).extracting(Link::href).containsExactly(
                                    "/" + GROUP_ROUTE + "/" + UploadedDocumentation.GROUP_PAGE_ONE + "/",
                                    "/" + GROUP_ROUTE + "/" + UploadedDocumentation.GROUP_PAGE_TWO + "/");
                        }),
                served("a page placed before a generated group comes directly before it in the chapter's list",
                        BUILDING_BLOCKS_ROUTE, html -> assertThat(labelsOf(chapterContents(html)))
                                .containsExactlyElementsOf(PLACED_ORDER)),
                served("a page placed before a generated group comes directly before it in the sidebar",
                        BUILDING_BLOCKS_ROUTE, html -> assertThat(sidebarItemsOf(html, BUILDING_BLOCKS_ROUTE))
                                .containsExactlyElementsOf(PLACED_ORDER)),
                served("the libraries group has a page of its own, and the library is in the sidebar beside it",
                        LIBRARIES_ROUTE, html -> {
                            assertThat(headingOf(html)).isEqualTo("Libraries");
                            assertThat(linkTextsOf(articleOf(html)))
                                    .anyMatch(text -> text.contains(DOCUMENTED_LIBRARY));
                            assertThat(textOf(sidebarOf(html))).contains("Libraries", DOCUMENTED_LIBRARY);
                        }),
                served("a library has a page of its own, linking to its structure",
                        LIBRARIES_ROUTE + "/" + DOCUMENTED_LIBRARY, html -> assertThat(linkTextsOf(articleOf(html)))
                                .anyMatch(text -> text.contains("Library Architecture"))),
                served("a library's structure has a landing page", DOCUMENTED_LIBRARY_ROUTE,
                        html -> assertThat(headingOf(html))
                                .isEqualTo("Library Architecture - " + DOCUMENTED_LIBRARY)),
                served("the one page the service writes for a library shows what the upload said",
                        DOCUMENTED_LIBRARY_ROUTE + "/intro/library-overview", html -> {
                            // A text of its own: the footer shows the service's version, which may start with it.
                            assertThat(articleOf(html)).containsPattern(
                                    ">\\s*" + Pattern.quote(UploadedDocumentation.LIBRARY_VERSION) + "\\s*<");
                            assertThat(textOf(articleOf(html))).contains(UploadedDocumentation.REVISION);
                        }),
                served("a chapter a library's team wrote is served", DOCUMENTED_LIBRARY_ROUTE + "/glossary/terms",
                        html -> assertThat(headingOf(html)).isEqualTo("The terms of the client")));
    }

    /**
     * Read from the HTML the service serves, without a browser: what these pages list, and in which order, is
     * the same before and after hydration, and {@link #anEntry_isALinkToItsOwnPage()} shows that it hydrates.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource
    void theServerRenderedPage(String what, String route, ThrowingConsumer<String> check) throws Throwable {
        String html = mockMvc.perform(get("/" + route + "/")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
        check.accept(html);
    }

    private static Arguments served(String what, String route, ThrowingConsumer<String> check) {
        return Arguments.of(what, route, check);
    }

    private record Link(String label, String href) {
    }

    private static final Pattern ANCHOR = Pattern.compile("<a\\b([^>]*)>(.*?)</a>", Pattern.DOTALL);
    private static final Pattern HREF = Pattern.compile("href=\"?([^\"\\s>]+)");
    private static final Pattern TAG = Pattern.compile("<(/?)(ul|li|a)\\b[^>]*>");

    /** The entries of the "In this chapter" list, which the page has to carry. */
    private static List<Link> chapterContents(String html) {
        Matcher list = Pattern.compile("<h2[^>]*>In this chapter</h2>\\s*<ul[^>]*>(.*?)</ul>", Pattern.DOTALL)
                .matcher(html);
        assertThat(list.find()).describedAs("the page lists its chapter's contents").isTrue();
        List<Link> links = new ArrayList<>();
        Matcher anchor = ANCHOR.matcher(list.group(1));
        while (anchor.find()) {
            Matcher href = HREF.matcher(anchor.group(1));
            links.add(new Link(textOf(anchor.group(2)), href.find() ? href.group(1) : null));
        }
        return links;
    }

    private static List<String> labelsOf(List<Link> links) {
        return links.stream().map(Link::label).toList();
    }

    /** The docs sidebar of a page as Docusaurus renders it on the server. */
    private static String sidebarOf(String html) {
        Matcher sidebar = Pattern.compile("<nav[^>]*class=\"?menu[\\s\"][\\s\\S]*?</nav>").matcher(html);
        assertThat(sidebar.find()).describedAs("the page has a sidebar").isTrue();
        return sidebar.group();
    }

    /** Where the sidebar's link to a category's own page is, which is where that category's item starts. */
    private static int sidebarCategoryLinkIn(String sidebar, String route) {
        Matcher link = Pattern.compile("<a\\b[^>]*href=\"?" + Pattern.quote("/" + route + "/") + "[\"\\s>]")
                .matcher(sidebar);
        assertThat(link.find()).describedAs("the sidebar links %s", route).isTrue();
        return link.start();
    }

    /** The opening tag of the sidebar item of a category, which carries whether it is collapsed. */
    private static String sidebarCategoryTagOf(String html, String route) {
        String sidebar = sidebarOf(html);
        int link = sidebarCategoryLinkIn(sidebar, route);
        int item = sidebar.lastIndexOf("<li", link);
        return sidebar.substring(item, sidebar.indexOf('>', item) + 1);
    }

    /**
     * The labels of a sidebar category's own items, in their order, without the items of a nested category.
     * <p>
     * The served HTML is minified, which leaves out every {@code </li>}: an item ends where the next one or
     * its list does.
     */
    private static List<String> sidebarItemsOf(String html, String route) {
        String sidebar = sidebarOf(html);
        Matcher tag = TAG.matcher(sidebar);
        tag.region(sidebarCategoryLinkIn(sidebar, route), sidebar.length());
        List<String> labels = new ArrayList<>();
        int depth = 0;
        while (tag.find()) {
            boolean closing = !tag.group(1).isEmpty();
            String name = tag.group(2);
            if (depth == 0 && name.equals("li")) {
                break;
            }
            if (name.equals("ul")) {
                depth += closing ? -1 : 1;
                if (depth <= 0) {
                    break;
                }
            } else if (depth == 1 && name.equals("a") && !closing) {
                int end = sidebar.indexOf("</a>", tag.end());
                labels.add(textOf(sidebar.substring(tag.end(), end)));
            }
        }
        return labels;
    }

    private static String headingOf(String html) {
        Matcher heading = Pattern.compile("<h1[^>]*>(.*?)</h1>", Pattern.DOTALL).matcher(html);
        assertThat(heading.find()).describedAs("the page has a heading").isTrue();
        return textOf(heading.group(1));
    }

    private static String articleOf(String html) {
        Matcher article = Pattern.compile("<article[^>]*>(.*?)</article>", Pattern.DOTALL).matcher(html);
        assertThat(article.find()).describedAs("the page has an article").isTrue();
        return article.group(1);
    }

    private static String provenanceOf(String html) {
        Matcher provenance = Pattern.compile("<aside[^>]*aria-label=\"Where this page came from\"[^>]*>(.*?)</aside>",
                Pattern.DOTALL).matcher(html);
        assertThat(provenance.find()).describedAs("the page says where it came from").isTrue();
        return provenance.group(1);
    }

    private static List<String> linkTextsOf(String html) {
        List<String> texts = new ArrayList<>();
        Matcher anchor = ANCHOR.matcher(html);
        while (anchor.find()) {
            texts.add(textOf(anchor.group(2)));
        }
        return texts;
    }

    /** What a reader reads of some HTML: no tags, and the entities React writes turned back into characters. */
    private static String textOf(String html) {
        return html.replaceAll("<[^>]+>", "").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#x27;", "'").replace("&#39;", "'").replace("&amp;", "&").strip();
    }
}
