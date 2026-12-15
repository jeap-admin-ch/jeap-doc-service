package ch.admin.bit.jeap.doc.web.site.browser;

import ch.admin.bit.jeap.doc.domain.BuildProperties;
import ch.admin.bit.jeap.doc.domain.PublicationProperties;
import ch.admin.bit.jeap.doc.domain.SearchIndex;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.port.BuiltSearchIndex;
import ch.admin.bit.jeap.doc.domain.port.CustomDocumentationRepository;
import ch.admin.bit.jeap.doc.domain.port.CustomDocumentationStorage;
import ch.admin.bit.jeap.doc.domain.port.PartPublication;
import ch.admin.bit.jeap.doc.domain.port.SearchIndexRepository;
import ch.admin.bit.jeap.doc.domain.port.SitePublicationStorage;
import ch.admin.bit.jeap.doc.sitegenerator.BuildWorkspaces;
import ch.admin.bit.jeap.doc.sitegenerator.NodeProcess;
import ch.admin.bit.jeap.doc.sitegenerator.PagefindSearchIndexBuilder;
import ch.admin.bit.jeap.doc.sitegenerator.SiteUrls;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.DefaultResourceLoader;
import java.util.UUID;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * The search, driven in a real browser against the running service.
 * <p>
 * <b>Against the service and not the files</b>, for the reason the whole browser suite exists: the
 * {@code Content-Security-Policy} applies to every path of a site, and it is what would silently stop the WASM
 * engine loading or the index being fetched. A suite serving the generated files itself sends no policy and
 * would be green either way.
 * <p>
 * And it types <b>key by key</b> rather than setting a value. The box loads the index when it is first used
 * and searches what has been typed; a value that arrives in one go can land before anything is listening -
 * which is a lesson from the suite this replaces, where the index was empty for four review rounds while every
 * test passed, because asserting that a file exists says nothing about whether typing a word finds anything.
 */
class SiteSearchBrowserIT extends SiteBrowserTestBase {

    /** A word in the body of the guide page and in no title or heading - so finding it needs the whole page. */
    private static final String IN_THE_BODY = "pipeline";

    /** A word on generated pages and on uploaded ones alike, so that narrowing by source has an effect. */
    private static final String ON_BOTH_KINDS_OF_PAGE = "documentation";

    @Autowired
    private SearchIndexRepository indexes;

    @Autowired
    private SitePublicationStorage publication;

    @Autowired
    private CustomDocumentationRepository documentation;

    @Autowired
    private CustomDocumentationStorage documentationStorage;

    @Autowired
    private MockMvc mockMvc;

    private static boolean indexed;

    @Override
    protected void prepareWhatIsServed() {
        super.prepareWhatIsServed();
        uploadTheMicrositeOnce();
        indexOnce();
    }

    /**
     * The microsite, uploaded for real before the index is built.
     * <p>
     * <b>The upload is what makes its content searchable at all.</b> Its pages are in no content tree - they
     * are served file by file from the prefix the row names - so the text is extracted when the bundle
     * arrives, and the index run reads that. Uploading after the index was built would say nothing.
     */
    private void uploadTheMicrositeOnce() {
        if (indexed) {
            return;
        }
        var request = put("/api/uploads/docs/{uploadId}", UUID.randomUUID())
                .contentType("application/zip").content(UploadedDocumentation.micrositeBundle());
        UploadedDocumentation.micrositeUpload(DOCUMENTED_SYSTEM).forEach(request::param);
        try {
            mockMvc.perform(request.with(authentication(
                            tokenWithRoles(uploadsRole(DOCUMENTED_SYSTEM, "write")))))
                    .andExpect(status().isCreated());
        } catch (Exception e) {
            throw new IllegalStateException("The microsite this suite searches could not be uploaded.", e);
        }
    }

    /**
     * <b>The whole page is indexed, and a hit is followed with a page load.</b> A reader who remembers a word
     * from the middle of a page has to find the page it is on, in the tree they are in - at the site root that
     * is the main environment, which has no prefix of its own.
     * <p>
     * The hit must not be routed to: the index is one over the whole site while a site is published as one
     * Docusaurus build per part, so a hit is routinely a page the build the reader is in has no route for, and
     * the router would answer it with that build's own "Page Not Found". Asserted by whether the document
     * survived rather than by publishing a site in two parts, which would cost a second build.
     * <p>
     * The dropdown carries the source chips and not the subject ones, which stay on the results page, and
     * Escape closes it, which is how a keyboard user leaves an open menu.
     */
    @Test
    void searchBox_whenAWordFromTheBodyIsTyped_thenTheHitLeadsToThePageItIsOn() {
        open("/");
        assertThat(searchBox()).isVisible();
        page.evaluate("() => { window.thisDocumentIsStillHere = true; }");

        typeIntoTheSearchBox(IN_THE_BODY);
        assertThat(firstHit()).isVisible();
        assertThat(chip("Generated")).isVisible();
        assertThat(chip("Uploaded HTML")).isVisible();
        assertEquals(0, chips().getByRole(AriaRole.BUTTON,
                        new Locator.GetByRoleOptions().setName("System")).count(),
                "the subject group stays on the results page");

        page.keyboard().press("Escape");
        assertThat(firstHit()).isHidden();

        typeIntoTheSearchBox(IN_THE_BODY);
        assertThat(firstHit()).isVisible();
        firstHit().click();

        page.waitForURL(url("/" + GUIDE_ROUTE + "/"));
        assertThat(guideTitle()).isVisible();
        assertThat(page.getByText(guideMarkerOf(mainEnvironment()))).isVisible();
        assertNull(page.evaluate("() => window.thisDocumentIsStillHere ?? null"),
                "the hit was routed to rather than loaded, so a hit in another part would have 404ed");
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * <b>The search is the tree the reader is in</b>, and it follows the switcher without being told. The
     * environments hold the same pages, so a query answered over all of them offers the same page once per
     * environment. The guide page says which copy it is, so the hit can be checked rather than the URL
     * guessed at.
     */
    @Test
    void searchBox_whenReadingAnEnvironment_thenOnlyThatEnvironmentsCopyIsFound() {
        SiteEnvironment dev = environmentNamed("dev");
        open("/" + GUIDE_ROUTE + "/");

        switcher().click();
        environmentLink(dev).click();
        page.waitForURL(url("/" + dev.id() + "/" + GUIDE_ROUTE + "/"));

        typeIntoTheSearchBox(IN_THE_BODY);
        assertThat(firstHit()).isVisible();
        firstHit().click();

        page.waitForURL(url("/" + dev.id() + "/" + GUIDE_ROUTE + "/"));
        assertThat(page.getByText(guideMarkerOf(dev))).isVisible();
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * <b>A hit leads to the page's route, not to its path, and says where it is.</b> The chapter folders are
     * numbered on disk and Docusaurus serves them without the number, so an index that took the path for the
     * route offered a dead link for every generated chapter. And every component of a system has a page
     * called "6. Runtime View", so the system and the component tell a reader which one they have found - on
     * one line, because a trail that wraps reads as two hits. The words that matched are marked.
     * <p>
     * The line is asserted by the rule rather than by the height: this fixture's names are short and would
     * fit on one line whatever the rule said.
     */
    @Test
    void searchBox_whenTheHitIsInANumberedChapter_thenItLeadsToThePageRatherThanTo404() {
        open("/");

        typeIntoTheSearchBox(COMPONENT_PAGE_WORD);

        assertThat(firstHit()).isVisible();
        assertThat(firstHit()).containsText(SYSTEM);
        assertThat(firstHit()).containsText(COMPONENT);
        Locator trail = firstHit().locator("[class*=where]").first();
        assertThat(trail).isVisible();
        assertEquals("nowrap", trail.evaluate("trail => getComputedStyle(trail).flexWrap"),
                "the trail may not wrap");
        assertEquals("nowrap",
                trail.evaluate("trail => getComputedStyle(trail.firstElementChild).whiteSpace"),
                "a step of the trail may not wrap");
        assertThat(firstHit().locator("mark").first()).hasText(COMPONENT_PAGE_WORD);

        firstHit().click();
        page.waitForURL(url("/" + COMPONENT_PAGE_ROUTE + "/"));
        assertThat(page.getByRole(AriaRole.HEADING,
                new Page.GetByRoleOptions().setName("6. Runtime View"))).isVisible();
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * The search page is the shell part's, at the site root, and it takes its scope from the query rather than
     * from the path it is on - which is the one thing about it that is not like every other page.
     * <p>
     * Its own box writes the query into the URL, so a result set stays a link somebody can share. It has no
     * environment control of its own: the navbar's switcher shows the environment the results are of, and
     * switching it there stays on the results page with the query kept. A result is a plain anchor, followed
     * in this tab, for the reason the navbar's box loads rather than routes.
     */
    @Test
    void searchPage_whenOpenedForAnEnvironment_thenItFindsThatEnvironmentsCopy() {
        SiteEnvironment dev = environmentNamed("dev");
        open("/search/?q=" + IN_THE_BODY);
        assertThat(resultsPageBox()).hasValue(IN_THE_BODY);

        resultsPageBox().fill("");
        resultsPageBox().pressSequentially(COMPONENT_PAGE_WORD,
                new Locator.PressSequentiallyOptions().setDelay(40));
        page.waitForURL("**/search/?q=" + COMPONENT_PAGE_WORD + "**");
        assertThat(page.locator("a[href='/" + COMPONENT_PAGE_ROUTE + "/']").first()).isVisible();

        switcher().click();
        environmentLink(dev).click();
        page.waitForURL("**/search/?q=" + COMPONENT_PAGE_WORD + "&env=" + dev.id());
        assertThat(page.locator("a[href='/" + dev.id() + "/" + COMPONENT_PAGE_ROUTE + "/']").first()).isVisible();
        assertThat(page.locator("#search-environment")).hasCount(0);
        assertThat(switcher()).containsText(dev.label());

        open("/search/?q=" + IN_THE_BODY + "&env=" + dev.id());
        // By where the result leads rather than by what it is called: this fixture's guide page has no front
        // matter, so its title is its file name, which is the documented fallback and not what this is about.
        Locator result = page.locator("a[href='/" + dev.id() + "/" + GUIDE_ROUTE + "/']").first();
        assertThat(result).isVisible();
        result.click();

        page.waitForURL(url("/" + dev.id() + "/" + GUIDE_ROUTE + "/"));
        assertThat(page.getByText(guideMarkerOf(dev))).isVisible();
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * <b>The whole path, from the upload to the reader.</b> A word that exists only inside an uploaded
     * microsite is typed, and what comes back is a hit that says which uploaded documentation it was found in
     * and opens the page framing that microsite at the file the word is on.
     * <p>
     * Nothing else asserts this end to end: the pages of a microsite are in no content tree, so they reach
     * the index only because the text was extracted when the bundle was uploaded - and the frame shows the
     * right file only because the record's URL carries {@code ?path=}, which the page reads.
     */
    @Test
    void searchBox_whenAWordInsideAMicrositeIsTyped_thenTheHitOpensTheFrameAtThatPage() {
        open("/");

        typeIntoTheSearchBox(UploadedDocumentation.ONLY_INSIDE_THE_MICROSITE);

        assertThat(firstHit()).isVisible();
        assertThat(firstHit()).containsText(UploadedDocumentation.MICROSITE_LABEL);
        firstHit().click();
        page.waitForFunction("() => document.documentElement.dataset.hasHydrated === 'true'");

        assertEquals(true, page.url().endsWith("?path=" + UploadedDocumentation.NESTED_PAGE),
                "the hit opens the page that frames the microsite, at the file the word is on: " + page.url());
        // The colour mode is appended after the path, so the source does not end with it.
        assertEquals(true, String.valueOf(page.locator("iframe").getAttribute("src"))
                        .contains("/" + UploadedDocumentation.NESTED_PAGE),
                "the frame points at the file: " + page.locator("iframe").getAttribute("src"));
        assertThat(page.frameLocator("iframe").locator("h1"))
                .hasText(UploadedDocumentation.NESTED_HEADING);
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * <b>The chips narrow the list, and the URL says so.</b> A narrowed result set is a link somebody can
     * share, which is the whole reason the selection lives in the URL rather than in the component. A chip
     * that is off still says what turning it on would bring - the real index's count for the query, not zero -
     * and the reset chip is how a reader gets back to everything.
     */
    @Test
    void searchPage_whenAChipIsTurnedOff_thenTheResultsNarrowAndTheUrlCarriesIt() {
        open("/search/?q=" + ON_BOTH_KINDS_OF_PAGE);
        int before = hitCount();

        chip("Generated").click();

        // The comma is percent-encoded, which is what URLSearchParams writes.
        page.waitForURL(url -> url.contains("source=markdown%2Chtml"));
        assertThat(chip("Generated")).hasAttribute("aria-pressed", "false");
        int narrowed = hitCount();
        assertEquals(true, narrowed < before,
                "turning the generated pages off left " + narrowed + " of " + before + " results");
        assertThat(chip("Generated").locator("[class*=count]")).hasText(Pattern.compile("^[1-9]\\d*$"));

        page.getByLabel("Show everything again").click();

        page.waitForURL(url -> !url.contains("source="));
        assertThat(chip("Generated")).hasAttribute("aria-pressed", "true");
        // The URL changes before the asynchronous search returns its additional results.
        Locator results = page.getByRole(AriaRole.LIST, new Page.GetByRoleOptions().setName("Search results"));
        assertThat(results.locator("li a[href]").nth(narrowed)).isVisible();
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * A chip by its label, inside the row of them: its accessible name carries the count as well, and the
     * navigation is full of buttons.
     */
    private Locator chip(String label) {
        return chips().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(label)).first();
    }

    private Locator chips() {
        return page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Narrow the results"));
    }

    /** The results themselves, by the name of the list they are in - the navigation is full of links too. */
    private int hitCount() {
        Locator hits = page.getByRole(AriaRole.LIST, new Page.GetByRoleOptions().setName("Search results"))
                .locator("li a[href]");
        hits.first().waitFor();
        return hits.count();
    }

    private Locator searchBox() {
        return page.locator("input.navbar__search-input").first();
    }

    /** The results page's own box, which is the one that is not the navbar's. */
    private Locator resultsPageBox() {
        return page.locator("input[type=search]:not(.navbar__search-input)").first();
    }

    /**
     * Puts a word into the box a key at a time, which is what opens the results: the box loads its index when
     * it is first used and searches what has been typed, and it debounces - so this waits for a hit rather
     * than assuming one is there.
     */
    private void typeIntoTheSearchBox(String word) {
        searchBox().click();
        searchBox().pressSequentially(word, new Locator.PressSequentiallyOptions().setDelay(40));
    }

    /** The first result in the dropdown. */
    private Locator firstHit() {
        return page.getByRole(AriaRole.OPTION).first();
    }

    private Locator guideTitle() {
        return page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("The upload guide"));
    }

    private Locator switcher() {
        return page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Switch environment").setExact(false));
    }

    private Locator environmentLink(SiteEnvironment environment) {
        // Scoped to the navbar: the footer's Environments group links to the same environments by the same
        // names, and an unscoped role-and-name query matches both.
        return page.locator(".navbar").getByRole(AriaRole.LINK,
                new Locator.GetByRoleOptions().setName(environment.label()).setExact(false));
    }

    private SiteEnvironment environmentNamed(String id) {
        return environments().stream().filter(environment -> environment.id().equals(id)).findFirst()
                .orElseThrow();
    }

    private SiteEnvironment mainEnvironment() {
        return environments().stream().filter(SiteEnvironment::main).findFirst().orElseThrow();
    }

    /**
     * Builds a real index over the same pages the served site was built from, and publishes it as the site's
     * current one - once for the whole JVM, as the site itself is.
     * <p>
     * It goes through {@link PagefindSearchIndexBuilder}, which writes the content itself: that is what makes
     * this an index of the same documentation rather than of a fixture that happens to look like it.
     */
    private void indexOnce() {
        synchronized (SiteSearchBrowserIT.class) {
            if (indexed) {
                return;
            }
            Site site = defaultSite();
            BuiltSearchIndex built = indexBuilder().build(site, SitePart.wholeSiteOf(site));
            long id = indexes.start(site.id(), "browser-test", Instant.now());
            String prefix = SearchIndex.prefixOf(site.id(), id);
            publication.publish(new PartPublication(prefix, prefix), built.directory());
            indexes.published(id, prefix, built.records(), Instant.now());
            indexBuilder().discard(built);
            indexed = true;
        }
    }

    private PagefindSearchIndexBuilder indexBuilder() {
        BuildProperties properties = new BuildProperties();
        properties.setNodeModulesDirectory(Path.of("target/site-install/node_modules").toAbsolutePath());
        properties.setWorkspaceDirectory(searchWorkspace());
        PublicationProperties publicationProperties = new PublicationProperties();
        publicationProperties.setUrl("http://localhost");
        SiteUrls urls = new SiteUrls(publicationProperties, "");
        return new PagefindSearchIndexBuilder(properties, new BuildWorkspaces(properties),
                fixtureSources(urls, properties), new NodeProcess(properties), documentation,
                documentationStorage, new DefaultResourceLoader(), Clock.systemUTC());
    }

    private static Path searchWorkspace() {
        try {
            return Files.createTempDirectory("jeap-doc-search-index-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

}
