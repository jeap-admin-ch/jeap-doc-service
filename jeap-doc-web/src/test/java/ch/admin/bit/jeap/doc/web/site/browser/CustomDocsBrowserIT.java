package ch.admin.bit.jeap.doc.web.site.browser;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a reader gets from documentation a team wrote, for a system no architecture model holds: a landing page
 * for a chapter only an upload created, and the page generated to say that the model is missing.
 * <p>
 * The site this drives has a system no architecture model holds, documented entirely by uploads - so nothing
 * that passes here can be coming from the generated half. Where an uploaded page is served, its place in the
 * sidebar and the repository it says it came from are read from the served HTML in
 * {@link ChapterContentsBrowserIT}.
 */
class CustomDocsBrowserIT extends SiteBrowserTestBase {

    /**
     * The chapter exists only because a page was uploaded into it - chapter 12 is one of the eight the
     * generator never writes - and a reader who opens it has to land on something.
     */
    @Test
    void aChapterNothingGenerates_hasALandingPageOfItsOwn() {
        Response response = open("/" + DOCUMENTED_CHAPTER_ROUTE + "/");

        assertThat(response.status()).isEqualTo(200);
        PlaywrightAssertions.assertThat(page.getByRole(AriaRole.HEADING,
                new Page.GetByRoleOptions().setName("Glossary").setLevel(1))).isVisible();
    }

    /**
     * A system nothing has deployed: one generated page says what is missing, and the chapters the team
     * wrote are there as they would be for any other system.
     * <p>
     * That page is one the template really generated, so it also carries the block saying where it came from -
     * in the same place as on an uploaded page, which is what makes <i>generated or custom</i> something a reader
     * sees rather than something the front matter records.
     */
    @Test
    void aSystemNoArchitectureModelHolds_saysSoAndShowsWhatWasWritten() {
        Response response = open("/systems/" + DOCUMENTED_SYSTEM
                                 + "/system-architecture/intro/not-in-the-architecture-model/");

        assertThat(response.status()).isEqualTo(200);
        PlaywrightAssertions.assertThat(page.getByText("does not hold the system")).isVisible();
        Locator provenance = page.getByLabel("Where this page came from");
        PlaywrightAssertions.assertThat(provenance).isVisible();
        PlaywrightAssertions.assertThat(provenance).containsText("Generated page");
        PlaywrightAssertions.assertThat(provenance).containsText("architecture model");
        // The time as a reader reads it: to the second, and no ISO instant.
        assertThat(provenance.textContent())
                .containsPattern("generated \\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.$")
                .doesNotContainPattern("\\dT\\d");

        assertThat(open("/" + DOCUMENTED_CHAPTER_ROUTE + "/zzz-first/").status()).isEqualTo(200);
        assertThat(open("/systems/" + DOCUMENTED_SYSTEM
                        + "/system-architecture/context-and-scope/system-context-view/").status())
                .describedAs("and nothing is generated from a model that does not hold it")
                .isEqualTo(404);
    }
}
