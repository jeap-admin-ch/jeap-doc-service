package ch.admin.bit.jeap.doc.domain;

import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureSnapshot;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelSource;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import ch.admin.bit.jeap.doc.domain.port.AbandonedSearchIndex;
import ch.admin.bit.jeap.doc.domain.port.PublishedPart;
import ch.admin.bit.jeap.doc.domain.port.PublishedSearchIndex;
import ch.admin.bit.jeap.doc.domain.port.SearchIndexRepository;
import ch.admin.bit.jeap.doc.domain.port.SitePublicationStorage;
import ch.admin.bit.jeap.doc.domain.port.StoredObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;

import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Which publication a path is served from, now that a site is published as several.
 */
@ExtendWith(MockitoExtension.class)
class PublishedDocumentationTest {

    private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
    private static final String SITE = Site.DEFAULT_SITE;

    @Mock
    private DocumentationBuildRepository builds;
    @Mock
    private SitePublicationStorage storage;

    private MovableClock clock;
    private PublicationProperties properties;
    private PublishedDocumentation documentation;

    /** Nothing has been indexed, unless a test publishes an index. */
    private final CurrentIndexOnly searchIndexes = new CurrentIndexOnly();

    @BeforeEach
    void setUp() {
        clock = new MovableClock(NOW);
        properties = new PublicationProperties();
        documentation = new PublishedDocumentation(new DisplayReadsOf(builds, null, searchIndexes, null),
                new DocumentationSites(new SiteProperties()),
                new SystemSitePartition(new TwoSystems(), new NoCustomDocumentation()), storage, properties, clock);
    }

    /**
     * A site whose shell has never been built has no front page and no navigation, so it counts as not
     * published - which is answered differently from a page that does not exist.
     */
    @Test
    void open_whenNothingIsPublished_thenNothingIsRead() {
        when(builds.publishedPartsOf(SITE)).thenReturn(List.of());

        assertThat(documentation.isPublished(SITE)).isFalse();
        assertThat(documentation.open(SITE, "index.html")).isEmpty();
        verify(storage, never()).open(any(), any());
    }

    @Test
    void open_thenAPathIsReadFromThePublicationOfThePartThatOwnsIt() {
        published(part(SitePart.SHELL, 42L), part("system-orders", 43L));
        when(storage.open(any(), any())).thenReturn(Optional.of(object()));

        documentation.open(SITE, "systems/orders/system-architecture/intro/index.html");
        documentation.open(SITE, "index.html");
        documentation.open(SITE, "systems/index.html");

        verify(storage).open("default/43", "systems/orders/system-architecture/intro/index.html");
        // The shell owns the site's own pages and everything no part claims - the systems index among them.
        verify(storage).open("default/42", "index.html");
        verify(storage).open("default/42", "systems/index.html");
    }

    /**
     * The environment trees of a system belong to the same part, which is the point of this axis: switching
     * environment on one system's page stays inside one publication.
     */
    @Test
    void open_thenEveryEnvironmentOfASystemIsServedFromOnePublication() {
        published(part(SitePart.SHELL, 42L), part("system-orders", 43L));
        when(storage.open(any(), any())).thenReturn(Optional.of(object()));

        documentation.open(SITE, "systems/orders/index.html");
        documentation.open(SITE, "dev/systems/orders/index.html");

        verify(storage).open("default/43", "systems/orders/index.html");
        verify(storage).open("default/43", "dev/systems/orders/index.html");
    }

    /**
     * The shared files of a site come from one prefix of their own, whichever part emitted them - it is what
     * lets two parts live under one base URL. See {@link SharedAssets}.
     */
    @Test
    void open_whenThePathIsAShared_thenItIsReadFromTheSharedPrefix() {
        published(part(SitePart.SHELL, 42L));
        when(storage.open(any(), any())).thenReturn(Optional.of(object()));

        documentation.open(SITE, "assets/js/main.a1b2c3.js");
        documentation.open(SITE, "img/logo.svg");

        verify(storage).open("default/shared", "assets/js/main.a1b2c3.js");
        verify(storage).open("default/shared", "img/logo.svg");
    }

    /**
     * <b>The upgrade from a whole-site publication.</b> Before a site was published in parts every file of a
     * build lay under that build's own prefix, shared or not, and the migration keeps that publication
     * serving as the shell. Its pages are therefore answered, and its stylesheets, scripts and images are
     * under the same old prefix rather than under the site's shared one, which no build of the new version has
     * written yet. Resolving a shared path to the shared prefix alone answered every one of them with a 404 -
     * the whole site arriving without its layout until the shell had been rebuilt, which is the last part of
     * the first pass.
     */
    @Test
    void open_whenTheSharedPrefixDoesNotHoldTheAsset_thenItIsReadFromTheOwningPartsPublication() {
        published(part(SitePart.SHELL, 42L));
        when(storage.open(eq("default/shared"), any())).thenReturn(Optional.empty());
        when(storage.open(eq("default/42"), any())).thenReturn(Optional.of(object()));

        assertThat(documentation.open(SITE, "assets/js/main.a1b2c3.js")).isPresent();

        InOrder inOrder = inOrder(storage);
        inOrder.verify(storage).open("default/shared", "assets/js/main.a1b2c3.js");
        inOrder.verify(storage).open("default/42", "assets/js/main.a1b2c3.js");
    }

    /**
     * And the fallback is a fallback: an asset the shared prefix does hold is read from there and the
     * publication of the part is not touched, so the extra lookup costs nothing on the ordinary path.
     */
    @Test
    void open_whenTheSharedPrefixHoldsTheAsset_thenNoPartsPublicationIsRead() {
        published(part(SitePart.SHELL, 42L), part("system-orders", 43L));
        when(storage.open(eq("default/shared"), any())).thenReturn(Optional.of(object()));

        assertThat(documentation.open(SITE, "assets/js/main.a1b2c3.js")).isPresent();

        verify(storage).open("default/shared", "assets/js/main.a1b2c3.js");
        verify(storage, never()).open(eq("default/42"), any());
        verify(storage, never()).open(eq("default/43"), any());
    }

    /**
     * <b>The fallback of a shared path is the shell, and only the shell.</b> No system part claims a
     * top-level {@code assets/} route, so the most specific part that owns one is always the shell - which is
     * exactly the publication the migration leaves the old whole-site build serving as. {@code exists} takes
     * the same route as {@code open}, so a caller that only asks is not told a file is missing that
     * {@code open} would find.
     */
    @Test
    void exists_whenTheSharedPrefixDoesNotHoldTheAsset_thenTheShellsPublicationIsAsked() {
        published(part(SitePart.SHELL, 42L), part("system-orders", 43L));
        when(storage.exists("default/shared", "img/logo.svg")).thenReturn(false);
        when(storage.exists("default/42", "img/logo.svg")).thenReturn(true);

        assertThat(documentation.exists(SITE, "img/logo.svg")).isTrue();

        verify(storage, never()).exists(eq("default/43"), any());
    }

    /**
     * A part that was published and whose files the retention has since removed holds nothing. Serving from it
     * would answer 404 for every one of its pages; the shell answers instead, and its own 404 page says so.
     */
    @Test
    void open_whenAPartsFilesAreGone_thenTheShellAnswers() {
        published(part(SitePart.SHELL, 42L),
                new PublishedPart("system-orders", null, NOW, "digest-of-orders", 12));
        when(storage.open(any(), any())).thenReturn(Optional.of(object()));

        documentation.open(SITE, "systems/orders/index.html");

        verify(storage).open("default/42", "systems/orders/index.html");
    }

    /**
     * A file of a page is one request of many: asking the database for every one of them would make the cost of
     * serving a page proportional to how many assets it has.
     */
    @Test
    void open_whenReadAgainWithinTheRefreshInterval_thenTheDatabaseIsAskedOnce() {
        published(part(SitePart.SHELL, 42L));
        when(storage.open(any(), any())).thenReturn(Optional.of(object()));

        documentation.open(SITE, "index.html");
        clock.advance(properties.getRefresh().dividedBy(2));
        documentation.open(SITE, "assets/js/main.js");

        verify(builds, times(1)).publishedPartsOf(SITE);
    }

    /**
     * ...but not for ever: another instance publishes, and this one has to pick it up without being told.
     */
    @Test
    void open_whenTheRefreshIntervalHasPassed_thenWhatAnotherInstancePublishedIsPickedUp() {
        when(builds.publishedPartsOf(SITE))
                .thenReturn(List.of(part(SitePart.SHELL, 42L)))
                .thenReturn(List.of(part(SitePart.SHELL, 43L)));
        when(storage.open(any(), any())).thenReturn(Optional.of(object()));

        documentation.open(SITE, "index.html");
        clock.advance(properties.getRefresh().plusSeconds(1));
        documentation.open(SITE, "index.html");

        verify(storage).open(eq("default/42"), any());
        verify(storage).open(eq("default/43"), any());
    }

    /**
     * When the cached entry of a site expires under load, one request reads it again and the others are served
     * what was read before. They neither ask the database too nor wait for the one that does.
     */
    @Test
    void open_whenTheRefreshIsUnderWay_thenTheOtherRequestsAreServedTheEarlierRead() throws Exception {
        published(part(SitePart.SHELL, 42L));
        when(storage.open(any(), any())).thenReturn(Optional.of(object()));
        documentation.open(SITE, "index.html");
        clock.advance(properties.getRefresh().plusSeconds(1));
        BlockingRead read = new BlockingRead(List.of(part(SitePart.SHELL, 43L)));
        doAnswer(read).when(builds).publishedPartsOf(SITE);

        Thread refreshing = Thread.ofPlatform().start(() -> documentation.open(SITE, "index.html"));
        read.awaitEntered();
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> documentation.open(SITE, "systems/index.html"));
        read.release();
        refreshing.join(Duration.ofSeconds(5));

        verify(storage).open("default/42", "systems/index.html");
        verify(storage).open("default/43", "index.html");
        verify(builds, times(2)).publishedPartsOf(SITE);
    }

    /**
     * A site that has never been read has nothing to serve meanwhile, so the requests that find it so wait for
     * the one read - and the database is asked once rather than once per request.
     */
    @Test
    void isPublished_whenManyRequestsFindASiteNotReadYet_thenItIsReadOnce() throws Exception {
        BlockingRead read = new BlockingRead(List.of(part(SitePart.SHELL, 42L)));
        doAnswer(read).when(builds).publishedPartsOf(SITE);
        Queue<Boolean> answers = new ConcurrentLinkedQueue<>();

        Thread first = Thread.ofPlatform().start(() -> answers.add(documentation.isPublished(SITE)));
        read.awaitEntered();
        List<Thread> waiting = new ArrayList<>();
        for (int request = 0; request < 5; request++) {
            waiting.add(Thread.ofPlatform().start(() -> answers.add(documentation.isPublished(SITE))));
        }
        awaitWaiting(waiting);
        read.release();
        first.join(Duration.ofSeconds(5));
        for (Thread thread : waiting) {
            thread.join(Duration.ofSeconds(5));
        }

        assertThat(answers).hasSize(6).containsOnly(true);
        verify(builds, times(1)).publishedPartsOf(SITE);
    }

    /**
     * A database that does not answer does not take the documentation down with it: what was read before goes on
     * being served, and the next attempt waits for another interval rather than coming with the next request.
     */
    @Test
    void open_whenTheRefreshFails_thenWhatWasReadBeforeIsServedUntilTheNextAttempt() {
        published(part(SitePart.SHELL, 42L));
        when(storage.open(any(), any())).thenReturn(Optional.of(object()));
        documentation.open(SITE, "index.html");
        clock.advance(properties.getRefresh().plusSeconds(1));
        doThrow(new IllegalStateException("the database did not answer")).when(builds).publishedPartsOf(SITE);

        assertThat(documentation.open(SITE, "index.html")).isPresent();
        documentation.open(SITE, "index.html");
        verify(builds, times(2)).publishedPartsOf(SITE);

        doReturn(List.of(part(SitePart.SHELL, 43L))).when(builds).publishedPartsOf(SITE);
        clock.advance(properties.getRefresh().plusSeconds(1));
        documentation.open(SITE, "index.html");

        verify(storage, times(3)).open("default/42", "index.html");
        verify(storage).open("default/43", "index.html");
    }

    /** Without an earlier read there is nothing to serve instead, so the failure is the answer - and not cached. */
    @Test
    void isPublished_whenTheFirstReadFails_thenItFailsAndTheNextRequestReadsAgain() {
        doThrow(new IllegalStateException("the database did not answer")).when(builds).publishedPartsOf(SITE);

        assertThatThrownBy(() -> documentation.isPublished(SITE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("the database did not answer");

        doReturn(List.of(part(SitePart.SHELL, 42L))).when(builds).publishedPartsOf(SITE);
        assertThat(documentation.isPublished(SITE)).isTrue();
    }

    /**
     * An index belongs to no part and has a prefix of its own, so it is read from there alone - with no fallback
     * to a part's publication, because an index is whole or it is not there.
     */
    @Test
    void open_whenThePathIsOfTheSearchIndex_thenItIsReadFromTheCurrentIndexAlone() {
        published(part(SitePart.SHELL, 42L));
        searchIndexes.current = new PublishedSearchIndex(7L, "default/search/7", 42, NOW, NOW);
        when(storage.open(any(), any())).thenReturn(Optional.empty());

        assertThat(documentation.open(SITE, "pagefind/pagefind-entry.json")).isEmpty();

        verify(storage).open("default/search/7", "pagefind/pagefind-entry.json");
        verify(storage, never()).open(eq("default/42"), any());
    }

    /**
     * A site with no index answers nothing for it, and the search box hides itself rather than throwing - so
     * what a reader sees is a site without a search, not a broken one.
     */
    @Test
    void open_whenTheSiteHasNoSearchIndex_thenNothingAndThePagesAreStillServed() {
        published(part(SitePart.SHELL, 42L));

        assertThat(documentation.open(SITE, "pagefind/pagefind-entry.json")).isEmpty();
        assertThat(documentation.isPublished(SITE)).isTrue();

        verify(storage, never()).open(any(), any());
    }

    private void published(PublishedPart... parts) {
        when(builds.publishedPartsOf(SITE)).thenReturn(List.of(parts));
    }

    /** Waits until every request is parked on the read another request is doing. */
    private static void awaitWaiting(List<Thread> requests) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (requests.stream().anyMatch(request -> request.getState() != Thread.State.WAITING)) {
            assertThat(System.nanoTime()).describedAs("the requests waiting for the read").isLessThan(deadline);
            Thread.sleep(5);
        }
    }

    /** A read of the published parts that does not return until the test lets it. */
    private static final class BlockingRead implements Answer<List<PublishedPart>> {

        private final List<PublishedPart> parts;
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch released = new CountDownLatch(1);

        private BlockingRead(List<PublishedPart> parts) {
            this.parts = parts;
        }

        @Override
        public List<PublishedPart> answer(InvocationOnMock invocation) throws InterruptedException {
            entered.countDown();
            assertThat(released.await(5, TimeUnit.SECONDS)).describedAs("the read was released").isTrue();
            return parts;
        }

        void awaitEntered() throws InterruptedException {
            assertThat(entered.await(5, TimeUnit.SECONDS)).describedAs("the read was started").isTrue();
        }

        void release() {
            released.countDown();
        }
    }

    private static PublishedPart part(String part, long buildId) {
        return new PublishedPart(part, "default/" + buildId, NOW, "digest-of-" + part, 12);
    }

    private static StoredObject object() {
        return new StoredObject(new ByteArrayInputStream(new byte[0]), 0, "\"tag\"", "text/html");
    }

    /** A landscape of two systems, so that a site has parts to resolve a path against. */
    private static final class TwoSystems implements ArchitectureModelSource {

        @Override
        public boolean isConfiguredFor(String environment) {
            return true;
        }

        @Override
        public Optional<String> sourceUrlOf(String environment) {
            return Optional.of("https://archrepo.example.ch");
        }

        @Override
        public Optional<Instant> lastSuccessfulImportAt(String environment) {
            return Optional.of(NOW);
        }

        @Override
        public ArchitectureSnapshot read(String environment) {
            return ArchitectureSnapshot.empty();
        }

        @Override
        public List<String> systemSlugsOf(String environment) {
            return List.of("orders", "tariffs");
        }
    }

    /** A clock a test can move, so the refresh interval can be crossed without waiting for it. */
    private static final class MovableClock extends Clock {

        private Instant now;

        private MovableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** A service whose sites have at most a current index, and none unless a test sets one. */
    private static final class CurrentIndexOnly implements SearchIndexRepository {

        private PublishedSearchIndex current;

        @Override
        public long start(String site, String instance, Instant startedAt) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void published(long id, String objectPrefix, int records, Instant finishedAt) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void failed(long id, String reason, Instant finishedAt) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<PublishedSearchIndex> currentOf(String site) {
            return Optional.ofNullable(current);
        }

        @Override
        public List<PublishedSearchIndex> supersededOf(String site, int keep) {
            return List.of();
        }

        @Override
        public List<AbandonedSearchIndex> abandoned(Instant runningStartedBefore,
                                                    Instant failedFinishedBefore) {
            return List.of();
        }

        @Override
        public void forget(long id) {
            throw new UnsupportedOperationException();
        }
    }
}
