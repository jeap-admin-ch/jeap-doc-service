package ch.admin.bit.jeap.doc.web.site.browser;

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
 * generated site.
 * <p>
 * The status codes and header values are unit-tested elsewhere. Here they are met the way a reader meets them -
 * followed, cached and revalidated by a real browser over a real socket, against a site the generator produced
 * rather than against a fixture written to suit the assertion.
 */
class SiteServingBrowserIT extends SiteBrowserTestBase {

    @SuppressWarnings("unchecked")
    @Test
    void fullGraphIsGeneratedPublishedAndLoadedUnderTheEnvironmentContext() {
        for (var environment : environments()) {
            open(environment.routePrefix() + "/");
            Object result = page.evaluate("""
                    async url => {
                        const response = await fetch(url);
                        return {status: response.status, type: response.headers.get('content-type'),
                                cache: response.headers.get('cache-control'), data: await response.json()};
                    }
                    """, url(environment.routePrefix() + "/reaction-graph.json"));
            var response = (java.util.Map<String, Object>) result;
            assertThat(response).containsEntry("status", 200);
            assertThat(response.get("type").toString()).contains("application/json");
            assertThat(response.get("cache").toString()).contains("no-cache");
            var data = (java.util.Map<String, Object>) response.get("data");
            assertThat(data).containsEntry("environment", environment.id());
            assertThat(data).containsEntry("site", defaultSite().id());
            assertThat((Boolean) data.get("available")).isTrue();
            var graph = (java.util.Map<String, Object>) data.get("graph");
            var nodes = (java.util.List<?>) graph.get("nodes");
            var node = (java.util.Map<String, Object>) nodes.getFirst();
            var identity = (java.util.Map<String, Object>) node.get("identity");
            assertThat(identity).containsEntry("key", "9007199254740993");
        }
    }


    /**
     * <b>The numbers of the run, fetched by the page that cannot generate them.</b>
     * <p>
     * A page cannot describe the build that writes it, so what the run cost is written beside the site as JSON
     * and the site template fetches it. Everything about that can go wrong quietly: the fetch is subject to the
     * site's own Content-Security-Policy, which permits {@code connect-src 'self'} and nothing else, and the
     * link the module takes the path from is written by the doc service while the JSON is written by it later.
     * This is the test that would catch either half drifting.
     */
    @Test
    void aboutThisDocumentation_thenTheNumbersOfTheRunAreFetchedAndShown() {
        Response response = open("/about-this-documentation/");

        assertThat(response.status()).isEqualTo(200);
        PlaywrightAssertions.assertThat(page.getByRole(AriaRole.HEADING,
                new Page.GetByRoleOptions().setName("About This Documentation").setLevel(1))).isVisible();
        // Inserted by the client module after the sentence under the heading, so its presence is the proof
        // that the file was found, fetched and read.
        PlaywrightAssertions.assertThat(page.getByText("Generated in")).isVisible();
        PlaywrightAssertions.assertThat(page.getByText("1 min 32 s")).isVisible();
        // And no memory row: the per-build peak is gone, because overlapping builds each reset the kernel's
        // mark the others were accumulating into - what the container does is a series to query.
        PlaywrightAssertions.assertThat(page.getByText("Memory of the container")).not().isVisible();
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * <b>What the page cannot carry, fetched and filled in.</b>
     * <p>
     * When a schedule fires next moves with the clock, so it is not written into the page at all: the page leaves
     * the cell empty, links the resource under the table, and a client module of the template fills the cell in
     * from one fetch, under the site's Content-Security-Policy. The two sides find each other by the column
     * headings, which {@code AboutThisDocumentationTest} compares.
     */
    @Test
    void aboutThisDocumentation_thenWhenEachScheduleFiresNextIsFilledIn() {
        List<String> fetched = Collections.synchronizedList(new ArrayList<>());
        page.onRequest(request -> {
            if (request.url().contains("/live-status")) {
                fetched.add(request.url());
            }
        });

        Response served = open("/about-this-documentation/");

        assertThat(served.status()).isEqualTo(200);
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
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * <b>Reached by a click rather than by a URL.</b> Opening the page directly loads a document, and the
     * client module runs once against a heading that was there before it started - which is the easy half. A
     * client-side route update is the half the module guards: it runs again, and its fetch may finish after the
     * reader has moved on, so it checks that the heading it captured is still in the document. That guard
     * over-firing would leave the table missing exactly here, and nowhere else.
     */
    @Test
    void aboutThisDocumentation_whenItIsReachedByAClick_thenTheNumbersAreStillShown() {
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
    }

    /**
     * Every route of the site is generated with a trailing slash, and a hand-typed or hand-shortened URL has
     * none. The redirect is permanent and therefore cached for ever, which is why it is only ever sent for a
     * route that exists - and why a browser following it has to land on the page rather than on another
     * redirect.
     */
    @Test
    void route_whenTypedWithoutItsTrailingSlash_thenTheReaderLandsOnThePage() {
        Response response = open("/" + GUIDE_ROUTE);

        PlaywrightAssertions.assertThat(page).hasURL(url("/" + GUIDE_ROUTE + "/"));
        assertThat(response.status()).isEqualTo(200);
        PlaywrightAssertions.assertThat(page.getByRole(AriaRole.HEADING,
                new Page.GetByRoleOptions().setName("The upload guide").setLevel(1))).isVisible();
        assertNothingWentWrongInTheBrowser();
    }

    /**
     * A path no site holds gets the site's own not-found page, with the status that says what it is. An empty
     * 404 would be the fallback for a site published before it had one; this site has one, and a reader should
     * see it with the navigation still around it.
     */
    @Test
    void unknownPath_thenTheSitesOwnNotFoundPageIsServedWithStatus404() {
        Response response = open("/there-is-no-such-page/");

        assertThat(response.status()).isEqualTo(404);
        PlaywrightAssertions.assertThat(page.getByText("Page Not Found")).isVisible();
        // The site's own page, not the container's: the navigation is still there.
        assertThat(switcherIsPresent()).isTrue();
        // Not assertNothingWentWrongInTheBrowser(): the browser logs the status of the document it asked for,
        // and here that status is the point - it is asserted above, from the response rather than from the
        // wording Chrome happens to log. An uncaught exception is never expected, so that half still holds.
        assertThat(pageErrors).describedAs("what the not-found page threw").isEmpty();
    }

    /**
     * The two caching rules the site depends on. The generator writes content-hashed names under
     * {@code assets/}, so those may be kept for good; everything else is replaced by the next build under the
     * same URL and must not be, or a reader is served yesterday's documentation after a deployment.
     */
    @Test
    void caching_thenThePagesRevalidateAndOnlyTheHashedAssetsAreKept() {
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
    }

    /**
     * What the {@code no-cache} above buys: the reader holds the version they were given, asks whether it is
     * still current, and is told so without the document crossing the network again. Everything but the hashed
     * assets does this on every request, so answering it with the whole page would be most of what this serves.
     */
    @Test
    void revalidation_whenTheReaderAlreadyHoldsTheVersion_thenNothingIsSentAgain() {
        Response document = open("/" + GUIDE_ROUTE + "/");
        String entityTag = document.headers().get("etag");

        // From the page itself, so the request carries the site's origin and the service's own
        // Content-Security-Policy applies to it, as it does to every request a page of the site makes.
        Object status = page.evaluate("""
                async (tag) => {
                    const response = await fetch(location.href, {headers: {'If-None-Match': tag}});
                    return response.status;
                }""", entityTag);

        assertThat(status).isEqualTo(304);
        assertNothingWentWrongInTheBrowser();
    }

    private boolean switcherIsPresent() {
        return page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Switch environment").setExact(false)).count() == 1;
    }
}
