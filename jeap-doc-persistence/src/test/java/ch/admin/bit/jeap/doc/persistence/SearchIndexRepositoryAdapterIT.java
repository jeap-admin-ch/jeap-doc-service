package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.SearchIndex;
import ch.admin.bit.jeap.doc.domain.port.SearchIndexRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SearchIndexRepositoryAdapterIT extends PostgresTestContainerBase {

    private static final Instant NOW = Instant.parse("2026-09-08T09:00:00Z");
    private static final String INSTANCE = "doc-service-1";

    @Autowired
    private SearchIndexRepository indexes;

    /**
     * A site of this test's own. The database is shared by every test of this module and nothing rolls back,
     * so a test that assumed an empty table would pass alone and fail in the suite - and the site is the
     * natural thing to separate them by, because it is what every one of these questions is asked about.
     */
    private String site;

    @BeforeEach
    void setUp(TestInfo test) {
        site = test.getTestMethod().orElseThrow().getName();
    }

    @Test
    void published_thenTheSiteIsServedFromIt() {
        long id = indexes.start(site, INSTANCE, NOW);

        indexes.published(id, SearchIndex.prefixOf(site, id), 4711, NOW.plusSeconds(30));

        assertThat(indexes.currentOf(site)).get().satisfies(index -> {
            assertThat(index.id()).isEqualTo(id);
            assertThat(index.objectPrefix()).isEqualTo(site + "/search/" + id);
            assertThat(index.records()).isEqualTo(4711);
            // Both instants, and the run's start is not decoration: it is what says whether the index covers
            // a publication, because a run writes the content it indexes when it begins.
            assertThat(index.startedAt()).isEqualTo(NOW);
            assertThat(index.builtAt()).isEqualTo(NOW.plusSeconds(30));
        });
    }

    /**
     * <b>A published run is never abandoned, whatever its age.</b> This is the assertion that matters most in
     * the class: what a site is served from is a published run, and an age rule that could reach one would
     * take the search off a site nobody has had to republish.
     */
    @Test
    void abandoned_thenAPublishedRunIsNeverOfferedForRemovalHoweverOldItIs() {
        publish(-1_000_000);

        assertThat(abandonedOfThisSite(NOW, NOW)).isEmpty();
    }

    /**
     * An instance killed between writing the files and recording that it had leaves the row on RUNNING. Once
     * its files are removed the run is forgotten, and not offered again.
     */
    @Test
    void abandoned_thenARunStillRunningLongEnoughAgoIsOfferedUntilItIsForgotten() {
        long killed = indexes.start(site, INSTANCE, NOW.minusSeconds(7200));

        assertThat(abandonedOfThisSite(NOW.minusSeconds(3600), NOW.minusSeconds(3600)))
                .extracting(ch.admin.bit.jeap.doc.domain.port.AbandonedSearchIndex::id)
                .containsExactly(killed);

        indexes.forget(killed);

        assertThat(abandonedOfThisSite(NOW.minusSeconds(3600), NOW.minusSeconds(3600))).isEmpty();
    }

    /** And a run that started a moment ago is one that is very probably still writing. */
    @Test
    void abandoned_thenARunThatStartedRecentlyIsLeftAlone() {
        indexes.start(site, INSTANCE, NOW.minusSeconds(60));

        assertThat(abandonedOfThisSite(NOW.minusSeconds(3600), NOW.minusSeconds(3600))).isEmpty();
    }

    @Test
    void abandoned_thenAFailedRunIsOfferedOnlyOnceItsRetentionHasPassed() {
        long failed = indexes.start(site, INSTANCE, NOW.minusSeconds(7200));
        indexes.failed(failed, "the indexer exited with 1", NOW.minusSeconds(7100));

        assertThat(abandonedOfThisSite(NOW.minusSeconds(9000), NOW.minusSeconds(9000)))
                .describedAs("it failed more recently than the retention").isEmpty();
        assertThat(abandonedOfThisSite(NOW.minusSeconds(9000), NOW.minusSeconds(3600)))
                .extracting(ch.admin.bit.jeap.doc.domain.port.AbandonedSearchIndex::id)
                .containsExactly(failed);
    }

    /** The run carries the site, because the prefix its files are under is worked out from the two. */
    @Test
    void abandoned_thenTheRunSaysWhichSiteItWasIndexing() {
        indexes.start(site, INSTANCE, NOW.minusSeconds(7200));

        assertThat(abandonedOfThisSite(NOW, NOW))
                .extracting(ch.admin.bit.jeap.doc.domain.port.AbandonedSearchIndex::site)
                .containsExactly(site);
    }

    /**
     * What the query offers, of this test's own site.
     * <p>
     * <b>The query itself is deliberately across every site</b> - one nightly pass clears the lot - and this
     * module's tests share a database, so an assertion over everything it returns would be an assertion about
     * whichever tests ran first.
     */
    private List<ch.admin.bit.jeap.doc.domain.port.AbandonedSearchIndex> abandonedOfThisSite(
            Instant runningStartedBefore, Instant failedFinishedBefore) {
        return indexes.abandoned(runningStartedBefore, failedFinishedBefore).stream()
                .filter(run -> run.site().equals(site))
                .toList();
    }

    private long publish(int secondsFromNow) {
        long id = indexes.start(site, INSTANCE, NOW.plusSeconds(secondsFromNow));
        indexes.published(id, SearchIndex.prefixOf(site, id), 100, NOW.plusSeconds(secondsFromNow + 10));
        return id;
    }
}
