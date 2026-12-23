package ch.admin.bit.jeap.doc.web.site.browser;

import ch.admin.bit.jeap.doc.domain.DocServiceVersion;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What only the running service shows: the answers {@code SiteRequestHandler} gives a browser loading a
 * generated site, and the client modules that fetch what a page cannot carry.
 * <p>
 * The status codes and header values are tested in {@code SiteApiIT} and {@code SiteCompressionIT}, the
 * reaction graph each environment publishes in {@code ReactionNetworkFilesTest} and {@link LandscapeChainIT}.
 * Here they are met the way a reader meets them - fetched under the site's Content-Security-Policy and cached
 * by a real browser over a real socket, against a site the generator produced rather than against a fixture
 * written to suit the assertion.
 */
class SiteServingBrowserIT extends SiteBrowserTestBase {

    /**
     * <b>What the page cannot carry, fetched and filled in.</b>
     * <p>
     * A page cannot describe the build that writes it, so what the run cost is written beside the site as JSON
     * and the site template fetches it. Everything about that can go wrong quietly: the fetch is subject to the
     * site's own Content-Security-Policy, which permits {@code connect-src 'self'} and nothing else, and the
     * link the module takes the path from is written by the doc service while the JSON is written by it later.
     * <p>
     * When a schedule fires next moves with the clock, so it is not written into the page at all: the page leaves
     * the cell empty, links the resource under the table, and a client module of the template fills the cell in
     * from one fetch. The two sides find each other by the column headings, which
     * {@code AboutThisDocumentationTest} compares.
     */
    @Test
    void aboutThisDocumentation_thenTheNumbersOfTheRunAndWhenEachScheduleFiresNextAreFilledIn() {
        List<String> fetched = Collections.synchronizedList(new ArrayList<>());
        List<String> versionRequests = Collections.synchronizedList(new ArrayList<>());
        page.onRequest(request -> {
            if (request.url().contains("/live-status")) {
                fetched.add(request.url());
            }
            if (request.url().endsWith("/ui-api/service")) {
                versionRequests.add(request.url() + " " + request.headers().containsKey("authorization"));
            }
        });

        Response served = open("/about-this-documentation/");

        assertThat(served.status()).isEqualTo(200);
        PlaywrightAssertions.assertThat(page.getByRole(AriaRole.HEADING,
                new Page.GetByRoleOptions().setName("About This Documentation").setLevel(1))).isVisible();
        // Inserted by the client module after the sentence under the heading, so its presence is the proof
        // that the file was found, fetched and read.
        PlaywrightAssertions.assertThat(page.getByText("Generated in")).isVisible();
        PlaywrightAssertions.assertThat(page.getByText("1 min 32 s")).isVisible();
        // And no memory row: the per-build peak is gone, because overlapping builds each reset the kernel's
        // mark the others were accumulating into - what the container does is a series to query.
        PlaywrightAssertions.assertThat(page.getByText("Memory of the container")).not().isVisible();

        // The source line the page carries whether or not anything is fetched, so that a reader with no scripts
        // can follow it themselves.
        PlaywrightAssertions.assertThat(page.locator("a[href$='/ui-api/sites/" + defaultSite().id()
                                                     + "/live-status']")).isVisible();
        // One cell per job of the service with a schedule. The architecture import has none here: no environment
        // of this site reads an architecture model.
        Locator filled = page.locator("span[data-jeap-doc-live]");
        PlaywrightAssertions.assertThat(filled).hasCount(4);
        for (int job = 0; job < 4; job++) {
            PlaywrightAssertions.assertThat(filled.nth(job)).containsText("(in ");
        }
        assertThat(fetched).hasSize(1);

        // The version of the service is not in the page, which would then change with every release: the footer
        // reads the running one, once and without a token, and the page names none of its own.
        PlaywrightAssertions.assertThat(page.locator("footer .footer__copyright"))
                .containsText("Running version " + DocServiceVersion.get() + ".");
        PlaywrightAssertions.assertThat(page.locator("article"))
                .containsText("What you are reading is generated by the jEAP Doc Service.");
        assertThat(versionRequests).singleElement().asString().endsWith(" false");

        // A generated page the architecture model had no part in must not claim it did: this one is written
        // from the doc service's own configuration and records, and says so in its doc_source.
        Locator provenance = page.getByLabel("Where this page came from");
        PlaywrightAssertions.assertThat(provenance).isVisible();
        PlaywrightAssertions.assertThat(provenance).containsText("Generated page");
        PlaywrightAssertions.assertThat(provenance).containsText("not from an architecture model");
        // A page with a generation date and no import names that date instead.
        PlaywrightAssertions.assertThat(provenance).containsText("generated");
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * <b>A reader moving through the site</b>: the caching rules a page is loaded under, a page reached by a click
     * rather than by a URL, and a path no site holds.
     * <p>
     * The generator writes content-hashed names under {@code assets/}, so those may be kept for good; everything
     * else is replaced by the next build under the same URL and must not be, or a reader is served yesterday's
     * documentation after a deployment.
     * <p>
     * Opening the page describing the documentation directly loads a document, and the client module runs once
     * against a heading that was there before it started - which is the easy half. A client-side route update is
     * the half the module guards: it runs again, and its fetch may finish after the reader has moved on, so it
     * checks that the heading it captured is still in the document. That guard over-firing would leave the table
     * missing exactly here, and nowhere else.
     * <p>
     * A path no site holds gets the site's own not-found page, with the status that says what it is, and the
     * navigation still around it.
     */
    @Test
    void aReaderMovingThroughTheSite_isServedTheCachingRulesTheNumbersAfterAClickAndTheSitesOwnNotFoundPage() {
        List<Response> responses = Collections.synchronizedList(new ArrayList<>());
        page.onResponse(responses::add);

        Response document = open("/" + GUIDE_ROUTE + "/");

        assertThat(document.headers()).containsEntry("cache-control", "no-cache");
        assertThat(document.headers().get("etag")).startsWith("W/\"");
        List<Response> assets = responses.stream()
                .filter(response -> response.url().contains("/assets/"))
                .toList();
        assertThat(assets).describedAs("the hashed assets of the page").isNotEmpty().allSatisfy(asset ->
                assertThat(asset.headers().get("cache-control")).contains("immutable"));

        open("/");
        // From the footer: the page links itself from the sidebar, the body and the pagination as well, and
        // any of them would do - the footer is the one every page of every environment carries.
        page.getByRole(AriaRole.CONTENTINFO)
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("About This Documentation"))
                .click();

        PlaywrightAssertions.assertThat(page.getByRole(AriaRole.HEADING,
                new Page.GetByRoleOptions().setName("About This Documentation").setLevel(1))).isVisible();
        PlaywrightAssertions.assertThat(page.getByText("1 min 32 s")).isVisible();
        assertNothingWentWrongInTheBrowser();

        Response notFound = open("/there-is-no-such-page/");

        assertThat(notFound.status()).isEqualTo(404);
        PlaywrightAssertions.assertThat(page.getByText("Page Not Found")).isVisible();
        // The site's own page, not the container's: the navigation is still there.
        assertThat(switcherIsPresent()).isTrue();
        // Not assertNothingWentWrongInTheBrowser(): the browser logs the status of the document it asked for,
        // and here that status is the point - it is asserted above, from the response rather than from the
        // wording Chrome happens to log. An uncaught exception is never expected, so that half still holds.
        assertThat(pageErrors).describedAs("what the not-found page threw").isEmpty();
    }

    private boolean switcherIsPresent() {
        return page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Switch environment").setExact(false)).count() == 1;
    }
}
