package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.BuildState;
import ch.admin.bit.jeap.doc.domain.BuildTrigger;
import ch.admin.bit.jeap.doc.domain.DocumentationBuild;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.Publication;
import ch.admin.bit.jeap.doc.domain.port.CompletedPublication;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import ch.admin.bit.jeap.doc.domain.port.PublicationTotals;
import ch.admin.bit.jeap.doc.domain.port.PublishedPart;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

class DocumentationBuildRepositoryAdapterIT extends PostgresTestContainerBase {

    private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
    private static final String INSTANCE = "doc-service-1";

    @Autowired
    private DocumentationBuildRepository builds;

    /** A publication is not over while one of its parts is still owed a build, which needs the requests. */
    @Autowired
    private ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository requests;

    /** For what the adapter does not do: deleting a build outright, and reading what the database is waiting on. */
    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;


    @Test
    void succeeded_thenTheBuildIsThePublishedOne() {
        String site = site("published");
        DocumentationBuild first = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        builds.succeeded(first.id(), "sites/" + site + "/" + first.id(), 12, 4096, 3000, "digest", NOW.plusSeconds(30));

        assertThat(builds.published(shell(site))).get().extracting(DocumentationBuild::id).isEqualTo(first.id());
        assertThat(builds.lastSuccessAt(site)).contains(NOW.plusSeconds(30));
        assertThat(builds.runningIds()).doesNotContain(first.id());
    }

    @Test
    void abandonRunning_thenAStrandedBuildStopsLookingLikeOneInProgress() {
        String site = site("stranded");
        DocumentationBuild stranded = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);

        assertThat(builds.abandonRunning(shell(site), NOW.plusSeconds(3600)))
                .singleElement()
                .satisfies(abandoned -> {
                    assertThat(abandoned.id()).isEqualTo(stranded.id());
                    // What triggered it decides whether the site is built again straight away, so the caller is
                    // handed the builds rather than a count.
                    assertThat(abandoned.trigger()).isEqualTo(BuildTrigger.IMPORT);
                    assertThat(abandoned.state()).isEqualTo(BuildState.ABANDONED);
                });

        assertThat(builds.runningIds()).doesNotContain(stranded.id());
        assertThat(builds.abandonRunning(shell(site), NOW.plusSeconds(3600))).isEmpty();
    }

    @Test
    void partsWithRunningBuilds_thenOnlyTheOnesThatOweABuildAndEachOnlyOnce() {
        String running = site("still-running");
        String finished = site("finished");
        builds.start(shell(running), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        builds.start(shell(running), BuildTrigger.UPLOAD, INSTANCE, NOW.plusSeconds(1), null);
        builds.failed(builds.start(shell(finished), BuildTrigger.IMPORT, INSTANCE, NOW, null).id(), "no", NOW);

        assertThat(builds.partsWithRunningBuilds()).contains(shell(running)).doesNotContain(shell(finished));
        assertThat(builds.partsWithRunningBuilds().stream().filter(shell(running)::equals)).hasSize(1);
    }

    @Test
    void abandonRunning_thenAnotherSitesRunningBuildIsUntouched() {
        DocumentationBuild other = builds.start(shell(site("untouched")), BuildTrigger.IMPORT, INSTANCE, NOW, null);

        builds.abandonRunning(shell(site("stranded-elsewhere")), NOW);

        assertThat(builds.runningIds()).contains(other.id());
    }

    /**
     * What is served for a site: the newest succeeded build of <b>each</b> part, with its prefix, its digest
     * and its page count in the right components.
     * <p>
     * The three publication queries all read the published parts, and their projections put same-typed
     * values next to each other - a swapped {@code part} and {@code objectPrefix} would pass validation and
     * serve the wrong prefix.
     */
    @Test
    void publishedPartsOf_thenItIsTheNewestSucceededBuildOfEveryPart() {
        String site = site("two-parts");
        PartKey orders = PartKey.of(site, "system-orders");
        superseded(shell(site));
        DocumentationBuild shell = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW.plusSeconds(10), null);
        builds.succeeded(shell.id(), "sites/" + site + "/shell", 12, 4096, 900, "shell-digest", NOW.plusSeconds(11));
        DocumentationBuild ofOrders = builds.start(orders, BuildTrigger.IMPORT, INSTANCE, NOW.plusSeconds(12), null);
        builds.succeeded(ofOrders.id(), "sites/" + site + "/orders", 30, 8192, 900, "orders-digest", NOW.plusSeconds(13));
        // A later failure of one part does not change what is published for it.
        DocumentationBuild failed = builds.start(orders, BuildTrigger.IMPORT, INSTANCE, NOW.plusSeconds(14), null);
        builds.failed(failed.id(), "exited with 1", NOW.plusSeconds(15));
        // Another site's parts are none of this site's business.
        String other = site("elsewhere");
        DocumentationBuild elsewhere = builds.start(shell(other), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        builds.succeeded(elsewhere.id(), "sites/" + other + "/shell", 99, 99, 99, "other-digest", NOW.plusSeconds(1));

        assertThat(builds.publishedPartsOf(site))
                .extracting(PublishedPart::part, PublishedPart::objectPrefix, PublishedPart::contentDigest,
                        PublishedPart::pageCount)
                .containsExactlyInAnyOrder(
                        tuple(SitePart.SHELL, "sites/" + site + "/shell", "shell-digest", 12),
                        tuple("system-orders", "sites/" + site + "/orders", "orders-digest", 30));
    }

    /** What the site adds up to: the published build of each part, and not the ones they superseded. */
    @Test
    void publishedTotalsOf_thenItSumsThePublishedPartsAndNothingElse() {
        String site = site("totals");
        superseded(shell(site));
        DocumentationBuild shell = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW.plusSeconds(10), null);
        builds.succeeded(shell.id(), "sites/" + site + "/shell", 12, 4096, 900, "digest", NOW.plusSeconds(11));
        DocumentationBuild orders = builds.start(PartKey.of(site, "system-orders"), BuildTrigger.IMPORT,
                INSTANCE, NOW.plusSeconds(12), null);
        builds.succeeded(orders.id(), "sites/" + site + "/orders", 30, 8192, 900, "digest", NOW.plusSeconds(13));

        assertThat(builds.publishedTotalsOf(site))
                .extracting(PublicationTotals::parts, PublicationTotals::pages, PublicationTotals::bytes)
                .containsExactly(2, 42, 12288L);
        assertThat(builds.publishedTotalsOf(site("nothing-published-" + UUID.randomUUID())))
                .isEqualTo(PublicationTotals.none());
    }

    /**
     * The age of the oldest published part is what says a part has quietly stopped being rebuilt, which the
     * newest publication of the site cannot.
     */
    @Test
    void oldestPublicationAt_thenItIsTheOlderOfTheTwoParts() {
        String site = site("oldest-part");
        DocumentationBuild shell = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        builds.succeeded(shell.id(), "sites/" + site + "/shell", 1, 1, 1, "digest", NOW.plusSeconds(1));
        DocumentationBuild orders = builds.start(PartKey.of(site, "system-orders"), BuildTrigger.IMPORT,
                INSTANCE, NOW.plusSeconds(3600), null);
        builds.succeeded(orders.id(), "sites/" + site + "/orders", 1, 1, 1, "digest", NOW.plusSeconds(3601));

        assertThat(builds.oldestPublicationAt(site)).contains(NOW.plusSeconds(1));
    }

    /**
     * A build whose lease was lost can still succeed, and after a newer build of the same part has. The newer one
     * stays the publication: it is the newest succeeded build by id that is served, not the one that finished last.
     */
    @Test
    void publishedPartsOf_whenAnOlderBuildSucceedsAfterANewerOne_thenTheNewerStaysPublished() {
        String site = site("late-success-" + UUID.randomUUID());
        DocumentationBuild older = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        DocumentationBuild newer = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW.plusSeconds(60), null);
        builds.succeeded(newer.id(), site + "/" + newer.id(), 1, 1, 1, "newer", NOW.plusSeconds(90));
        builds.succeeded(older.id(), site + "/" + older.id(), 1, 1, 1, "older", NOW.plusSeconds(120));

        assertThat(builds.publishedPartsOf(site)).extracting(PublishedPart::objectPrefix)
                .containsExactly(site + "/" + newer.id());
        assertThat(builds.published(shell(site))).get().extracting(DocumentationBuild::id).isEqualTo(newer.id());
    }

    /**
     * Two builds of one part that succeed at the same time: the second success waits for the first to commit,
     * and the build with the higher id is published whichever of them commits first. For the first publication
     * of a part the wait is on the unique index, for any later one on the row that is there.
     */
    @ParameterizedTest(name = "newer commits first: {0}, part published before: {1}")
    @CsvSource({"true, false", "false, false", "true, true", "false, true"})
    void succeeded_whenTwoBuildsOfAPartSucceedAtOnce_thenTheNewerIsPublished(boolean newerCommitsFirst,
                                                                            boolean publishedBefore)
            throws Exception {
        String site = site("concurrent-success-" + UUID.randomUUID());
        if (publishedBefore) {
            superseded(shell(site));
        }
        DocumentationBuild older = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        DocumentationBuild newer = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW.plusSeconds(1), null);

        race(site, newerCommitsFirst ? newer : older, newerCommitsFirst ? older : newer, false);

        assertThat(builds.publishedPartsOf(site)).extracting(PublishedPart::objectPrefix)
                .containsExactly(site + "/" + newer.id());
        assertThat(builds.publishedTotalsOf(site)).extracting(PublicationTotals::parts).isEqualTo(1);
    }

    /**
     * The newer success rolls back while the older one waits for it. The older one then publishes: the waiting
     * insert takes the place of the one that never committed, or updates the row that was there before.
     */
    @ParameterizedTest(name = "part published before: {0}")
    @CsvSource({"false", "true"})
    void succeeded_whenTheSuccessItWaitsForRollsBack_thenItIsPublished(boolean publishedBefore) throws Exception {
        String site = site("rolled-back-success-" + UUID.randomUUID());
        if (publishedBefore) {
            superseded(shell(site));
        }
        DocumentationBuild older = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        DocumentationBuild newer = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW.plusSeconds(1), null);

        race(site, newer, older, true);

        assertThat(builds.publishedPartsOf(site)).extracting(PublishedPart::objectPrefix)
                .containsExactly(site + "/" + older.id());
        assertThat(builds.published(shell(site))).get().extracting(DocumentationBuild::id).isEqualTo(older.id());
    }

    /**
     * A success that reached the database although the caller saw it fail is then recorded as failed, and its
     * objects are deleted. The part falls back to its previous publication rather than naming objects that are
     * gone, and the next build of unchanged content is not skipped because of it.
     */
    @Test
    void failed_afterItsSuccessWasCommitted_thenThePartFallsBackToThePreviousPublication() {
        String site = site("undone-success-" + UUID.randomUUID());
        DocumentationBuild previous = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        succeed(site, previous);
        DocumentationBuild undone = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW.plusSeconds(1), null);
        succeed(site, undone);

        builds.failed(undone.id(), "the commit's answer was lost", NOW.plusSeconds(120));

        assertThat(builds.publishedPartsOf(site)).extracting(PublishedPart::objectPrefix)
                .containsExactly(site + "/" + previous.id());
        assertThat(builds.published(shell(site))).get().extracting(DocumentationBuild::id).isEqualTo(previous.id());
    }

    /** Without an earlier publication to fall back to, the part has none, as before it was ever built. */
    @Test
    void aborted_afterTheOnlySuccessOfThePartWasCommitted_thenThePartHasNoPublication() {
        String site = site("undone-only-success-" + UUID.randomUUID());
        DocumentationBuild undone = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        succeed(site, undone);

        builds.aborted(undone.id(), "this instance is stopping", NOW.plusSeconds(120));

        assertThat(builds.publishedPartsOf(site)).isEmpty();
        assertThat(builds.published(shell(site))).isEmpty();
    }

    /**
     * Runs two successes of one part at once. The first holds its transaction open until the second is waiting
     * for its lock, then commits or rolls back.
     */
    private void race(String site, DocumentationBuild first, DocumentationBuild second, boolean firstRollsBack)
            throws Exception {
        CountDownLatch succeededFirst = new CountDownLatch(1);
        CountDownLatch endFirst = new CountDownLatch(1);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> firstEnds = executor.submit(() -> transaction.executeWithoutResult(status -> {
                succeed(site, first);
                if (firstRollsBack) {
                    status.setRollbackOnly();
                }
                succeededFirst.countDown();
                awaitQuietly(endFirst);
            }));
            assertThat(succeededFirst.await(10, TimeUnit.SECONDS)).isTrue();
            Future<?> secondEnds = executor.submit(() -> succeed(site, second));
            await().atMost(Duration.ofSeconds(10)).until(this::aSuccessIsWaitingOnALock);
            endFirst.countDown();
            firstEnds.get(10, TimeUnit.SECONDS);
            secondEnds.get(10, TimeUnit.SECONDS);
        }
    }

    /** The build that serves a part cannot be deleted while it does: the reference fails the transaction. */
    @Test
    void deletingThePublishedBuild_thenTheReferenceRefusesIt() {
        String site = site("referenced-" + UUID.randomUUID());
        DocumentationBuild build = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        succeed(site, build);

        assertThatThrownBy(() -> jdbc.update("delete from documentation_build where id = ?", build.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(builds.publishedPartsOf(site)).hasSize(1);
    }

    /**
     * The one-off fill of the table picks the newest succeeded build of each part by id, and nothing of a part
     * that has never succeeded.
     */
    @Test
    void migration_thenEachPartIsServedFromItsNewestSucceededBuild() {
        String schema = "published_part_migration";
        jdbc.execute("drop schema if exists " + schema + " cascade");
        try {
            migrate(schema, "1.17.0");
            jdbc.update("insert into " + schema + ".documentation_build (id, site, part, trigger_kind, state, "
                        + "started_at, finished_at, instance, object_prefix, content_digest, page_count, "
                        + "size_in_bytes) values "
                        + "(51, 'catalog', 'shell', 'IMPORT', 'SUCCEEDED', now(), now(), 'test', 'catalog/51', 'a', 1, 10), "
                        + "(52, 'catalog', 'shell', 'IMPORT', 'SUCCEEDED', now(), now(), 'test', 'catalog/52', 'b', 2, 20), "
                        + "(53, 'catalog', 'shell', 'IMPORT', 'FAILED', now(), now(), 'test', null, null, 0, 0), "
                        + "(54, 'catalog', 'system-orders', 'IMPORT', 'SUCCEEDED', now(), now(), 'test', 'catalog/54', 'c', 3, 30), "
                        + "(55, 'catalog', 'system-shipping', 'IMPORT', 'FAILED', now(), now(), 'test', null, null, 0, 0)");

            migrate(schema, "latest");

            assertThat(jdbc.queryForList("select part, build_id, object_prefix, content_digest, page_count, "
                                         + "size_in_bytes from " + schema + ".documentation_published_part "
                                         + "where site = 'catalog' order by part"))
                    .containsExactly(
                            Map.of("part", "shell", "build_id", 52L, "object_prefix", "catalog/52",
                                    "content_digest", "b", "page_count", 2, "size_in_bytes", 20L),
                            Map.of("part", "system-orders", "build_id", 54L, "object_prefix", "catalog/54",
                                    "content_digest", "c", "page_count", 3, "size_in_bytes", 30L));
        } finally {
            jdbc.execute("drop schema if exists " + schema + " cascade");
        }
    }

    /** On connections of its own, so that the schema it works in is not left set on those of the pool. */
    private static void migrate(String schema, String target) {
        PostgreSQLContainer container = DocPostgresTestContainer.container();
        Flyway.configure().dataSource(container.getJdbcUrl(), container.getUsername(), container.getPassword())
                .schemas(schema).target(target).load().migrate();
    }

    private void succeed(String site, DocumentationBuild build) {
        builds.succeeded(build.id(), site + "/" + build.id(), 1, 1, 1, "digest-" + build.id(), NOW.plusSeconds(60));
    }

    /** Whether a statement on the published parts is waiting for another transaction's lock. */
    private boolean aSuccessIsWaitingOnALock() {
        Integer waiting = jdbc.queryForObject("""
                select count(*) from pg_stat_activity
                 where datname = current_database() and wait_event_type = 'Lock'
                   and query like '%insert into documentation_published_part%'
                """, Integer.class);
        return waiting != null && waiting > 0;
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** A build of the part that succeeded and was then superseded by a later one. */
    private void superseded(PartKey part) {
        DocumentationBuild old = builds.start(part, BuildTrigger.IMPORT, INSTANCE, NOW, null);
        builds.succeeded(old.id(), "sites/superseded/" + old.id(), 7, 7, 7, "old-digest", NOW.plusSeconds(1));
    }

    @Test
    void deleteFinishedBefore_thenOnlyFinishedBuildsGo() {
        String site = site("history");
        DocumentationBuild finished = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        builds.failed(finished.id(), "exited with 1", NOW.plusSeconds(1));
        DocumentationBuild running = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);

        assertThat(builds.deleteFinishedBefore(NOW.plusSeconds(600))).isPositive();

        assertThat(builds.recentOf(shell(site), 10)).extracting(DocumentationBuild::id)
                .doesNotContain(finished.id());
        assertThat(builds.runningIds()).contains(running.id());
    }

    /**
     * The newest succeeded build of a part is not only a record, it is the publication - and a part whose
     * content does not move is not rebuilt at all, so its publication is routinely older than the retention.
     * The statement spares the build each published part names, so no caller has to name the rows to spare.
     */
    @Test
    void deleteFinishedBefore_thenWhatEachPartPublishedIsKeptWhateverItsAge() {
        String site = site("published-and-old");
        DocumentationBuild superseded = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        builds.succeeded(superseded.id(), site + "/" + superseded.id(), 1, 1, 1, "digest", NOW.plusSeconds(1));
        DocumentationBuild shell = builds.start(shell(site), BuildTrigger.UPLOAD, INSTANCE, NOW.plusSeconds(2), null);
        builds.succeeded(shell.id(), site + "/" + shell.id(), 1, 1, 1, "digest", NOW.plusSeconds(3));
        PartKey orders = PartKey.of(site, "system-orders");
        DocumentationBuild ofOrders = builds.start(orders, BuildTrigger.IMPORT, INSTANCE, NOW, null);
        builds.succeeded(ofOrders.id(), site + "/" + ofOrders.id(), 1, 1, 1, "digest", NOW.plusSeconds(1));

        int removed = builds.deleteFinishedBefore(NOW.plusSeconds(600));

        assertThat(removed).describedAs("the superseded build of the shell").isPositive();
        // Both parts keep theirs, and the part nothing configures any more would too: it is the rows that
        // decide, not a keep-set a caller assembled from the model.
        assertThat(builds.published(shell(site))).get().extracting(DocumentationBuild::id)
                .isEqualTo(shell.id());
        assertThat(builds.published(orders)).get().extracting(DocumentationBuild::id)
                .isEqualTo(ofOrders.id());
        assertThat(builds.recentOf(shell(site), 10)).extracting(DocumentationBuild::id)
                .doesNotContain(superseded.id());
    }

    /**
     * Cutting between the halves of a surrogate pair leaves an unpaired surrogate, which PostgreSQL refuses when
     * it encodes to UTF-8 - turning a recorded failure into a second, unrelated one.
     */
    @Test
    void failed_whenTheReasonIsFullOfEmoji_thenItIsStillStored() {
        String site = site("emoji-failure");
        DocumentationBuild build = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        String reason = "\uD83D\uDCC4".repeat(20_000);

        DocumentationBuild recorded = builds.failed(build.id(), reason, NOW.plusSeconds(10));

        assertThat(recorded.failureReason()).isNotBlank();
        assertThat(builds.published(shell(site))).isEmpty();
    }

    /**
     * Once a superseded site's objects are gone, the retention must stop offering it - otherwise every build
     * from then on lists a prefix that is already empty and logs a removal that happened long ago.
     */
    @Test
    void forgetObjectPrefix_thenTheRetentionStopsOfferingIt() {
        String site = site("forgotten");
        String firstPrefix = null;
        for (int run = 0; run < 4; run++) {
            DocumentationBuild build = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW.plusSeconds(run), null);
            String prefix = site + "/" + build.id();
            builds.succeeded(build.id(), prefix, 1, 1, 1, "digest", NOW.plusSeconds(run + 1));
            if (run == 0) {
                firstPrefix = prefix;
            }
        }
        assertThat(builds.prefixesBeyondRetention(shell(site), 2)).contains(firstPrefix);

        builds.forgetObjectPrefix(firstPrefix);

        assertThat(builds.prefixesBeyondRetention(shell(site), 2)).doesNotContain(firstPrefix);
        // The build itself is still on the record; only where its objects were is forgotten.
        assertThat(builds.published(shell(site))).isPresent();
    }

    /** The copy that serving reads forgets the prefix too, so it never names objects that are gone. */
    @Test
    void forgetObjectPrefix_whenItIsThePublishedOne_thenServingNoLongerNamesIt() {
        String site = site("forgotten-published-" + UUID.randomUUID());
        DocumentationBuild build = builds.start(shell(site), BuildTrigger.IMPORT, INSTANCE, NOW, null);
        succeed(site, build);

        builds.forgetObjectPrefix(site + "/" + build.id());

        assertThat(builds.publishedPartsOf(site)).singleElement()
                .satisfies(part -> assertThat(part.objectPrefix()).isNull());
    }

    @Test
    void forgetPart_thenTheBuildsOfThatPartGoAndNoOthers() {
        String site = site("forget-part-" + UUID.randomUUID());
        String otherSite = site("forget-part-elsewhere-" + UUID.randomUUID());
        PartKey orders = PartKey.of(site, "system-orders");
        PartKey shipping = PartKey.of(site, "system-shipping");
        PartKey ordersElsewhere = PartKey.of(otherSite, "system-orders");
        DocumentationBuild published = builds.start(orders, BuildTrigger.IMPORT, INSTANCE, NOW, null);
        builds.succeeded(published.id(), site + "/" + published.id(), 1, 1, 1, "digest", NOW.plusSeconds(1));
        builds.failed(builds.start(orders, BuildTrigger.UPLOAD, INSTANCE, NOW.plusSeconds(2), null).id(), "no",
                NOW.plusSeconds(3));
        DocumentationBuild ofShipping = builds.failed(
                builds.start(shipping, BuildTrigger.IMPORT, INSTANCE, NOW, null).id(), "no", NOW.plusSeconds(1));
        DocumentationBuild elsewhere = builds.failed(
                builds.start(ordersElsewhere, BuildTrigger.IMPORT, INSTANCE, NOW, null).id(), "no", NOW.plusSeconds(1));

        assertThat(builds.forgetPart(orders)).isEqualTo(2);

        assertThat(builds.recentOf(orders, 10)).isEmpty();
        assertThat(builds.published(orders)).isEmpty();
        assertThat(builds.publishedPartsOf(site)).isEmpty();
        assertThat(builds.recentOf(shipping, 10)).extracting(DocumentationBuild::id)
                .containsExactly(ofShipping.id());
        assertThat(builds.recentOf(ordersElsewhere, 10)).extracting(DocumentationBuild::id)
                .containsExactly(elsewhere.id());
    }

    // ---- the wall clock of a full publication ----

    /**
     * <b>The number an operator waits for.</b> Its parts are built on several instances, so no single one of
     * them knows when the last of them finished - only the rows do, and only once every part is done.
     */
    @Test
    void lastCompletedPublicationOf_thenItIsTheElapsedTimeOfTheWholeAskAndNotTheSumOfItsParts() {
        String site = site("publication-elapsed");
        Publication publication = new Publication("one-ask", NOW);
        finished(site, "system-orders", publication, NOW.plusSeconds(100));
        finished(site, "system-shipping", publication, NOW.plusSeconds(300));

        CompletedPublication completed = builds.lastCompletedPublicationOf(site).orElseThrow();

        // 300 seconds of elapsed, over 400 seconds of work: the parts ran at the same time.
        assertThat(completed.duration()).isEqualTo(Duration.ofSeconds(300));
        assertThat(completed.parts()).isEqualTo(2);
        assertThat(completed.id()).isEqualTo("one-ask");
    }

    /** The newest, so that a graph of it steps once per publication rather than reporting the first ever. */
    @Test
    void lastCompletedPublicationOf_whenTwoAreOver_thenItIsTheNewer() {
        String site = site("publication-newest");
        finished(site, "system-orders", new Publication("older", NOW), NOW.plusSeconds(60));
        finished(site, "system-orders", new Publication("newer", NOW.plusSeconds(3600)),
                NOW.plusSeconds(3700));

        assertThat(builds.lastCompletedPublicationOf(site).orElseThrow().id()).isEqualTo("newer");
    }

    /**
     * A publication with a part still building is not over. Reporting its elapsed time would read as a
     * publication getting slower, when it is simply not finished.
     */
    @Test
    void lastCompletedPublicationOf_whenOnePartIsStillBuilding_thenThatPublicationIsNotReported() {
        String site = site("publication-running");
        Publication publication = new Publication("half-done", NOW);
        finished(site, "system-orders", publication, NOW.plusSeconds(100));
        builds.start(PartKey.of(site, "system-shipping"), BuildTrigger.MANUAL, INSTANCE, NOW, publication);

        assertThat(builds.lastCompletedPublicationOf(site)).isEmpty();
    }

    /**
     * Nor is one whose parts have not all started. Without this the publication would report the elapsed time
     * of the few parts that got through before the rest were queued behind another instance's work.
     */
    @Test
    void lastCompletedPublicationOf_whenOnePartIsStillOwedABuild_thenThatPublicationIsNotReported() {
        String site = site("publication-owed");
        Publication publication = new Publication("still-owed", NOW);
        finished(site, "system-orders", publication, NOW.plusSeconds(100));
        requests.request(PartKey.of(site, "system-shipping"), BuildTrigger.MANUAL, NOW, publication, true);

        assertThat(builds.lastCompletedPublicationOf(site)).isEmpty();

        requests.claim(PartKey.of(site, "system-shipping"));
    }

    /** An upload builds one part and is no publication, so it must not be reported as one. */
    @Test
    void lastCompletedPublicationOf_whenTheBuildsBelongToNoPublication_thenThereIsNothingToReport() {
        String site = site("publication-none");
        finished(site, "system-orders", null, NOW.plusSeconds(100));

        assertThat(builds.lastCompletedPublicationOf(site)).isEmpty();
    }

    /** A build of one part of a publication, run and finished. */
    private void finished(String site, String part, Publication publication, Instant finishedAt) {
        DocumentationBuild build = builds.start(PartKey.of(site, part), BuildTrigger.MANUAL, INSTANCE,
                publication == null ? NOW : publication.requestedAt(), publication);
        builds.succeeded(build.id(), site + "/" + build.id(), 12, 4096, 3000, "digest-" + part,
                finishedAt);
    }

    private static String site(String name) {
        return "build-it-" + name;
    }

    /** The shell part of a site, which is the part every one of these builds is of. */
    private static PartKey shell(String site) {
        return PartKey.shellOf(site);
    }
}
