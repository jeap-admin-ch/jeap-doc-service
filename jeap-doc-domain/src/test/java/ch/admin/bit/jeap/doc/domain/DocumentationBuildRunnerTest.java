package ch.admin.bit.jeap.doc.domain;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinkLookup;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinkLookups;
import ch.admin.bit.jeap.doc.domain.deploymentlog.InMemoryLinkLookups;
import ch.admin.bit.jeap.doc.domain.port.BuiltSite;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository;
import ch.admin.bit.jeap.doc.domain.port.PartPublication;
import ch.admin.bit.jeap.doc.domain.port.PreparedPart;
import ch.admin.bit.jeap.doc.domain.port.PublishedSite;
import ch.admin.bit.jeap.doc.domain.port.SiteBuildException;
import ch.admin.bit.jeap.doc.domain.port.SiteBuildTimeoutException;
import ch.admin.bit.jeap.doc.domain.port.SiteBuilder;
import ch.admin.bit.jeap.doc.domain.port.SitePublicationStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.mockito.InOrder;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DocumentationBuildRunnerTest {


    private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
    private static final String SITE = Site.DEFAULT_SITE;
    /** Every site has a shell part, and a site with no architecture repository has only that one. */
    private static final PartKey SHELL = PartKey.shellOf(SITE);

    @Mock
    private DocumentationBuildRequestRepository requests;
    @Mock
    private DocumentationBuildRepository builds;
    @Mock
    private SiteBuilder siteBuilder;
    @Mock
    private SitePublicationStorage publication;

    private DocumentationSites sites;
    private BuildProperties properties;
    private RecordingExclusiveWork locks;
    private RecordingBuildMetrics metrics;
    private ArchitectureModelReadiness readiness;
    private RecordingSearchIndexing searchIndexing;
    private InMemoryLinkLookups linkLookups;
    private DeploymentLogLinkLookups deploymentLinks;
    /** What the container did while a build ran - set by the tests that are about the line it produces. */
    private DocumentationBuildRunner runner;

    @BeforeEach
    void setUp() {
        sites = new DocumentationSites(new SiteProperties());
        properties = new BuildProperties();
        locks = new RecordingExclusiveWork();
        readiness = new ArchitectureModelReadiness(NoArchitectureRepository.INSTANCE);
        metrics = new RecordingBuildMetrics();
        searchIndexing = new RecordingSearchIndexing();
        linkLookups = new InMemoryLinkLookups();
        deploymentLinks = new DeploymentLogLinkLookups(linkLookups);
        runner = new DocumentationBuildRunner(requests, builds, sites,
                new SystemSitePartition(NoArchitectureRepository.INSTANCE, new NoCustomDocumentation()), siteBuilder, publication,
                properties, metrics, locks, readiness, searchIndexing, deploymentLinks,
                Clock.fixed(NOW, ZoneOffset.UTC));

        when(builds.start(any(), any(), anyString(), any(), any())).thenReturn(build(7L, BuildState.RUNNING));
        when(siteBuilder.prepare(anyLong(), any(), any(), any())).thenAnswer(invocation -> new PreparedPart(
                invocation.getArgument(0), invocation.getArgument(2), Path.of("workspace"), "digest-of-now"));
        when(siteBuilder.generate(any())).thenReturn(new BuiltSite(Path.of("build"), 12, 4096, 900, Map.of()));
        when(publication.publish(any(), any())).thenAnswer(invocation -> {
            PartPublication where = invocation.getArgument(0);
            return new PublishedSite(where == null ? null : where.prefix(), 30, 4096);
        });
    }

    /**
     * The reason on the row is the generator's own message, and nothing else. It used to carry a clause about
     * what the container held; the per-build peak is gone - what the container does is a series to query.
     */
    @Test
    void runOnce_whenTheBuildFails_thenTheReasonIsWhatTheGeneratorSaid() {
        pending(SITE);
        when(siteBuilder.generate(any()))
                .thenThrow(new SiteBuildException("The site generator exited with 137."));

        assertThat(runner.runOnce()).isTrue();

        ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
        verify(builds).failed(eq(7L), reason.capture(), any());
        assertThat(reason.getValue()).isEqualTo("The site generator exited with 137.");
    }

    /**
     * <b>Every line one build logs names the site, the part and the build.</b>
     * <p>
     * It is what makes a performance trace a lookup rather than a match: the generator's output arrives under
     * one thread name for every build of an instance, and an instance builds several at once.
     * <p>
     * <b>And the context is gone when the build is.</b> The slots share a thread pool, so a value left behind
     * is inherited by the next build on that thread and labels its lines with this part - a wrong answer,
     * which is worse than none. One slot here, so the build runs on this thread and the second assertion is
     * about the thread the first one was made on.
     */
    @Test
    void runOnce_thenWhatABuildLogsNamesItAndTheContextIsGoneAfterwards() {
        properties.setMaxConcurrentParts(1);
        pending(SITE);
        Map<String, String> whileBuilding = new HashMap<>();
        when(siteBuilder.generate(any())).thenAnswer(invocation -> {
            Map<String, String> context = MDC.getCopyOfContextMap();
            if (context != null) {
                whileBuilding.putAll(context);
            }
            return new BuiltSite(Path.of("build"), 12, 4096, 900, Map.of());
        });

        assertThat(runner.runOnce()).isTrue();

        assertThat(whileBuilding)
                .containsEntry(BuildLogContext.SITE, SITE)
                .containsEntry(BuildLogContext.PART, SHELL.part())
                .containsEntry(BuildLogContext.BUILD_ID, "7");
        assertThat(MDC.getCopyOfContextMap())
                .describedAs("cleared, or the next build on this thread is logged as this one")
                .isNullOrEmpty();
    }

    @Test
    void runOnce_whenNothingIsPending_thenNothingHappens() {
        when(requests.pending()).thenReturn(List.of());

        assertThat(runner.runOnce()).isFalse();

        verify(siteBuilder, never()).generate(any());
    }

    /**
     * <b>A pass that published something ends by making it searchable.</b> The index is over the whole site
     * and a build is one part of it, so indexing per build would index the site once per part and throw all
     * but one away; the end of the pass is the first moment at which everything owed has been published.
     */
    @Test
    void runOnce_whenAPartWasPublished_thenTheSiteIsIndexedOnceAtTheEnd() {
        pending(SITE);

        runner.runOnce();

        assertThat(searchIndexing.indexed()).containsExactly(SITE);
    }

    /** The pages a deployment site was written with are what its details link to, once it is published. */
    @Test
    void runOnce_whenADeploymentSiteIsPublished_thenItsPagesAreStoredForTheDetails() {
        pending(SITE);
        DeploymentLogLinkLookup lookup = aLookup();
        when(siteBuilder.generate(any())).thenReturn(new BuiltSite(Path.of("build"), 12, 4096, 900, Map.of(), lookup));

        runner.runOnce();

        assertThat(linkLookups.of(SITE)).containsSame(lookup);
    }

    /** No link leads to a page of a build that was not published. */
    @Test
    void runOnce_whenTheDeploymentSiteIsNotPublished_thenItsPagesAreNotStored() {
        pending(SITE);
        when(siteBuilder.generate(any())).thenReturn(new BuiltSite(Path.of("build"), 12, 4096, 900, Map.of(), aLookup()));
        when(publication.publish(any(), any())).thenThrow(new IllegalStateException("the bucket is gone"));

        runner.runOnce();

        assertThat(linkLookups.of(SITE)).isEmpty();
    }

    /** The links are optional: a lookup that cannot be stored costs them, not the publication. */
    @Test
    void runOnce_whenThePagesCannotBeStored_thenThePublicationStands() {
        pending(SITE);
        when(siteBuilder.generate(any())).thenReturn(new BuiltSite(Path.of("build"), 12, 4096, 900, Map.of(), aLookup()));
        linkLookups.failWith(new IllegalStateException("database timeout"));

        assertThat(runner.runOnce()).isTrue();

        verify(builds).succeeded(eq(7L), any(), anyInt(), anyLong(), anyLong(), any(), any());
        verify(builds, never()).failed(anyLong(), any(), any());
        assertThat(searchIndexing.indexed()).containsExactly(SITE);
    }

    private static DeploymentLogLinkLookup aLookup() {
        return new DeploymentLogLinkLookup(NOW, Map.of("shipping", "systems/shipping/"), Map.of(), Map.of());
    }

    /** A pass that built nothing has nothing to index, and the index it has is still the right one. */
    @Test
    void runOnce_whenNothingWasBuilt_thenNothingIsIndexed() {
        when(requests.pending()).thenReturn(List.of());

        runner.runOnce();

        assertThat(searchIndexing.indexed()).isEmpty();
    }

    /**
     * <b>Indexing cannot fail a publication.</b> The parts are already published by the time it runs, so a
     * site whose index could not be built serves its new pages with the search it had before - which is worth
     * an error in the log and nothing else.
     */
    @Test
    void runOnce_whenTheIndexingFails_thenThePublicationStands() {
        pending(SITE);
        searchIndexing.failWith(new IllegalStateException("the indexer exited with 1"));

        assertThat(runner.runOnce()).describedAs("the pass published a part, whatever the index did").isTrue();

        verify(builds).succeeded(anyLong(), anyString(), anyInt(), anyLong(), anyLong(), anyString(), any());
    }

    /**
     * The order the whole design rests on: the lock first, then the request, then the inputs.
     */
    @Test
    void runOnce_thenTheLockIsTakenBeforeTheRequestIsClaimedAndTheRequestBeforeAnythingIsRead() {
        pending(SITE);

        assertThat(runner.runOnce()).isTrue();

        assertThat(locks.taken).containsExactly(DocumentationBuildRunner.LOCK_PREFIX + SHELL);
        InOrder order = inOrder(requests, siteBuilder, publication, builds);
        order.verify(requests).claim(SHELL);
        order.verify(siteBuilder).generate(any());
        order.verify(publication).publish(any(), any());
        order.verify(builds).succeeded(eq(7L), anyString(), anyInt(), anyLong(), anyLong(), anyString(), any());
    }

    /**
     * Claiming first and then finding the lock held would throw the request away, and nobody would ask again
     * until the next upload or the next schedule.
     */
    @Test
    void runOnce_whenAnotherInstanceHoldsTheLock_thenTheRequestStaysPending() {
        pending(SITE);
        locks.setRefuse(true);

        assertThat(runner.runOnce()).isFalse();

        verify(requests, never()).claim(SHELL);
        verify(siteBuilder, never()).generate(any());
    }

    @Test
    void runOnce_whenTheRequestWasClaimedByAnotherInstanceMeanwhile_thenNothingIsBuilt() {
        when(requests.pending()).thenReturn(List.of(new BuildRequest(SHELL, NOW, BuildTrigger.UPLOAD, null, false)));
        when(requests.claim(SHELL)).thenReturn(Optional.empty());

        assertThat(runner.runOnce()).isFalse();

        verify(siteBuilder, never()).generate(any());
    }

    /**
     * Two sites configured on this instance, so that a tick has more than one part to choose from. Both have
     * one part - their shell - because neither reads an architecture model here.
     */
    private void withTwoSitesConfigured() {
        SiteProperties configured = new SiteProperties();
        configured.setSites(new java.util.LinkedHashMap<>(java.util.Map.of(
                Site.DEFAULT_SITE, new SiteProperties.Site(),
                "governance", new SiteProperties.Site())));
        sites = new DocumentationSites(configured);
        runner = new DocumentationBuildRunner(requests, builds, sites,
                new SystemSitePartition(NoArchitectureRepository.INSTANCE, new NoCustomDocumentation()), siteBuilder, publication,
                properties, metrics, locks, readiness, searchIndexing, deploymentLinks,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /**
     * An instance not knowing a site is not evidence that no instance does: during a rolling deployment that
     * <b>adds</b> a site, half the instances have it and half do not, and the ones that do not would otherwise
     * delete the requests the others are serving. A claimed request is gone, so the build would simply never
     * run and nothing would say why.
     */
    @Test
    void runOnce_whenTheSiteIsUnknownAndTheRequestIsRecent_thenItIsLeftForAnInstanceThatKnowsIt() {
        when(requests.pending()).thenReturn(List.of(new BuildRequest(PartKey.shellOf("gone"),
                NOW.minus(Duration.ofSeconds(30)), BuildTrigger.UPLOAD, null, false)));

        assertThat(runner.runOnce()).isFalse();

        verify(requests, never()).claim(PartKey.shellOf("gone"));
        verify(siteBuilder, never()).generate(any());
    }

    /**
     * A site that really is gone must not leave its request growing the age gauge for ever, so it is dropped
     * once no instance has served it for long enough that no deployment could still be in progress.
     */
    @Test
    void runOnce_whenTheSiteIsUnknownAndNobodyHasServedTheRequest_thenItIsDropped() {
        when(requests.pending()).thenReturn(List.of(new BuildRequest(PartKey.shellOf("gone"),
                NOW.minus(Duration.ofHours(24)), BuildTrigger.UPLOAD, null, false)));

        assertThat(runner.runOnce()).isFalse();

        verify(requests).claim(PartKey.shellOf("gone"));
        verify(siteBuilder, never()).generate(any());
    }

    /**
     * The age that decides is the part's own. One part of a site having waited all day says nothing about a
     * part asked for seconds ago, and dropping the fresh one would lose a build nothing asks for again.
     */
    @Test
    void runOnce_whenAnotherPartOfTheUnknownSiteIsOld_thenTheFreshRequestIsStillLeftAlone() {
        PartKey waiting = PartKey.of("gone", "system-orders");
        PartKey fresh = PartKey.of("gone", "system-shipping");
        when(requests.pending()).thenReturn(List.of(
                new BuildRequest(waiting, NOW.minus(Duration.ofHours(24)), BuildTrigger.UPLOAD, null, false),
                new BuildRequest(fresh, NOW.minus(Duration.ofSeconds(5)), BuildTrigger.UPLOAD, null, false)));

        assertThat(runner.runOnce()).isFalse();

        verify(requests).claim(waiting);
        verify(requests, never()).claim(fresh);
    }

    /**
     * A site removed from the configuration while a build of it was running would otherwise leave a row that is
     * RUNNING for ever: warned about on every tick, and pinning a workspace the sweep may then never remove.
     */
    @Test
    void runOnce_whenASiteIsGoneButLeftARunningBuild_thenThatBuildIsGivenUpOnUnderItsLock() {
        when(requests.pending()).thenReturn(List.of());
        when(builds.partsWithRunningBuilds()).thenReturn(Set.of(PartKey.shellOf("gone")));
        when(builds.abandonRunning(eq(PartKey.shellOf("gone")), any()))
                .thenReturn(List.of(build(3L, BuildState.RUNNING).abandonedAt(NOW)));

        assertThat(runner.runOnce()).isFalse();

        verify(builds).abandonRunning(eq(PartKey.shellOf("gone")), any());
        verify(builds, never()).start(any(), any(), anyString(), any(), any());
        // Under the lock, because the sites are per-instance configuration: an instance that still has this one
        // is entitled to be building it, and marking a live build as abandoned would be false evidence.
        assertThat(locks.taken).containsExactly(DocumentationBuildRunner.LOCK_PREFIX + PartKey.shellOf("gone"));
        assertThat(metrics.abandoned).containsExactly("gone:1");
    }

    @Test
    void runOnce_whenTheSiteGeneratorFails_thenTheBuildFailsAndWhatIsPublishedStaysPublished() {
        pending(SITE);
        when(siteBuilder.generate(any())).thenThrow(new SiteBuildException("exited with 1"));

        assertThat(runner.runOnce()).isTrue();

        verify(builds).failed(eq(7L), eq("exited with 1"), any());
        assertThat(metrics.results).containsExactly("failed:" + SITE + ":UPLOAD");
        verify(builds, never()).succeeded(anyLong(), anyString(), anyInt(), anyLong(), anyLong(),
                anyString(), any());
        verify(publication, never()).publish(any(), any());
        verify(siteBuilder).discard(7L);
    }

    /**
     * A build that ran out of time is failed on the row like any other - there is one way for a build to end
     * badly - but counted apart, because it is not put right the way a broken build is and because its
     * duration is the budget every time.
     */
    @Test
    void runOnce_whenTheSiteGeneratorTimesOut_thenTheBuildIsFailedOnTheRowAndCountedAsATimeout() {
        pending(SITE);
        when(siteBuilder.generate(any()))
                .thenThrow(new SiteBuildTimeoutException("did not finish within PT15M"));

        assertThat(runner.runOnce()).isTrue();

        verify(builds).failed(eq(7L), eq("did not finish within PT15M"), any());
        assertThat(metrics.results).containsExactly("timed-out:" + SITE + ":UPLOAD");
        verify(siteBuilder).discard(7L);
    }

    @Test
    void runOnce_whenPublishingFails_thenTheBuildFailsAndTheWorkspaceIsStillRemoved() {
        pending(SITE);
        when(publication.publish(any(), any())).thenThrow(new IllegalStateException("the bucket said no"));

        assertThat(runner.runOnce()).isTrue();

        verify(builds).failed(eq(7L), eq("the bucket said no"), any());
        verify(siteBuilder).discard(7L);
        assertThat(metrics.results).containsExactly("failed:" + SITE + ":UPLOAD");
    }

    /**
     * <b>A build that fails takes its objects with it.</b> The upload runs before the row says SUCCEEDED, so a
     * failure in between leaves a whole part's output behind - and nothing else would ever remove it: the
     * retention only offers prefixes of successful builds, and nothing under the published sites is expired by
     * age. The row is what makes this safe: this build never became the published one, so the prefix named
     * after its identifier is referenced by nothing.
     */
    @Test
    void runOnce_whenPublishingFails_thenWhatTheBuildHadUploadedIsRemoved() {
        pending(SITE);
        when(publication.publish(any(), any())).thenThrow(new IllegalStateException("the bucket said no"));

        assertThat(runner.runOnce()).isTrue();

        InOrder order = inOrder(builds, publication);
        order.verify(builds).failed(eq(7L), anyString(), any());
        order.verify(publication).delete(SITE + "/7");
    }

    /** Losing the objects of a failed build must not lose the record that it failed. */
    @Test
    void runOnce_whenPublishingFailsAndSoDoesTheCleanUp_thenTheFailureIsStillRecorded() {
        pending(SITE);
        when(publication.publish(any(), any())).thenThrow(new IllegalStateException("the bucket said no"));
        doThrow(new IllegalStateException("and it said no again")).when(publication).delete(SITE + "/7");

        assertThat(runner.runOnce()).isTrue();

        verify(builds).failed(eq(7L), eq("the bucket said no"), any());
        assertThat(metrics.results).containsExactly("failed:" + SITE + ":UPLOAD");
    }

    @Test
    void runOnce_thenABuildOfThisSiteThatLostItsLeaseIsGivenUpOnFirst() {
        pending(SITE);
        abandons(SITE, build(3L, BuildState.RUNNING, BuildTrigger.UPLOAD));

        runner.runOnce();

        InOrder order = inOrder(builds);
        order.verify(builds).abandonRunning(eq(SHELL), any());
        order.verify(builds).start(eq(SHELL), any(), anyString(), any(), any());
    }

    /**
     * The recovery this whole arrangement exists for: nothing asks for the build any more - the request was
     * claimed when it started - so the row that is still running is what says one is owed.
     */
    @Test
    void runOnce_whenABuildWasLeftRunningAndNothingAsksForIt_thenTheSiteIsBuiltAsARecovery() {
        when(requests.pending()).thenReturn(List.of());
        when(requests.claim(SHELL)).thenReturn(Optional.empty());
        when(builds.partsWithRunningBuilds()).thenReturn(Set.of(SHELL));
        abandons(SITE, build(3L, BuildState.RUNNING, BuildTrigger.UPLOAD));

        assertThat(runner.runOnce()).isTrue();

        verify(builds).start(eq(SHELL), eq(BuildTrigger.RECOVERY), anyString(), any(), any());
        verify(builds).succeeded(eq(7L), anyString(), anyInt(), anyLong(), anyLong(), anyString(), any());
    }

    /**
     * One automatic attempt is a crashed instance; two in a row is a build that kills whatever runs it, and
     * repeating it would be a crash loop rather than a recovery.
     */
    @Test
    void runOnce_whenTheLostBuildWasItselfARecovery_thenItIsNotRunAgain() {
        when(requests.pending()).thenReturn(List.of());
        when(requests.claim(SHELL)).thenReturn(Optional.empty());
        when(builds.partsWithRunningBuilds()).thenReturn(Set.of(SHELL));
        abandons(SITE, build(3L, BuildState.RUNNING, BuildTrigger.RECOVERY));

        assertThat(runner.runOnce()).isFalse();

        verify(builds).abandonRunning(eq(SHELL), any());
        verify(builds, never()).start(any(), any(), anyString(), any(), any());
    }

    /**
     * A request beats a recovery: it is the newer fact, and it carries what actually asked.
     */
    @Test
    void runOnce_whenTheSiteIsBothRequestedAndWasLeftRunning_thenTheRequestIsTheTrigger() {
        pending(SITE);
        when(builds.partsWithRunningBuilds()).thenReturn(Set.of(SHELL));
        abandons(SITE, build(3L, BuildState.RUNNING, BuildTrigger.UPLOAD));

        assertThat(runner.runOnce()).isTrue();

        verify(builds).start(eq(SHELL), eq(BuildTrigger.UPLOAD), anyString(), any(), any());
    }

    /**
     * A site that is named twice - once by its request and once by its leftover row - is still one site, and one
     * build per tick.
     */
    @Test
    void runOnce_whenASiteIsBothRequestedAndRunning_thenItIsConsideredOnce() {
        pending(SITE);
        when(builds.partsWithRunningBuilds()).thenReturn(Set.of(SHELL));

        assertThat(runner.runOnce()).isTrue();

        verify(builds, times(1)).start(eq(SHELL), any(), anyString(), any(), any());
    }

    /**
     * Nothing pending and nothing left running is the ordinary tick, and it must not take a lock: it happens
     * every poll interval on every instance.
     */
    @Test
    void runOnce_whenNothingIsPendingAndNothingWasLeftRunning_thenNoLockIsTaken() {
        when(requests.pending()).thenReturn(List.of());
        when(builds.partsWithRunningBuilds()).thenReturn(Set.of());

        assertThat(runner.runOnce()).isFalse();

        assertThat(locks.taken).isEmpty();
    }

    @Test
    void runOnce_thenTheWorkspacesOfBuildsThatAreNoLongerRunningAreSweptFirst() {
        pending(SITE);
        when(builds.runningIds()).thenReturn(Set.of(7L));

        runner.runOnce();

        verify(siteBuilder).sweepWorkspaces(Set.of(7L));
    }

    @Test
    void runOnce_thenTheSiteIsPublishedUnderTheBuildThatProducedIt() {
        pending(SITE);

        runner.runOnce();

        verify(publication).publish(any(), any());
    }

    /**
     * The retention runs after the new site is the published one, so a reader is never left without a site while
     * the old one is being deleted.
     */
    @Test
    void runOnce_thenSitesBeyondTheRetentionAreRemovedAfterTheNewOneIsPublished() {
        pending(SITE);
        when(builds.prefixesBeyondRetention(SHELL, properties.getRetention()))
                .thenReturn(List.of(SITE + "/3", SITE + "/4"));

        runner.runOnce();

        InOrder order = inOrder(builds, publication);
        order.verify(builds).succeeded(eq(7L), anyString(), anyInt(), anyLong(), anyLong(), anyString(), any());
        order.verify(publication).delete(SITE + "/3");
        order.verify(publication).delete(SITE + "/4");
    }

    /**
     * Once a build is the published site, nothing that runs after it may take that back. A database hiccup
     * while measuring it or clearing away what it superseded used to rewrite the row as FAILED - and while
     * stopping, as ABORTED with the published objects deleted.
     */
    @Test
    void runOnce_whenTheHousekeepingAfterAPublicationFails_thenTheBuildStaysPublished() {
        pending(SITE);
        when(builds.prefixesBeyondRetention(any(), anyInt()))
                .thenThrow(new IllegalStateException("the database went away"));

        assertThat(runner.runOnce()).isTrue();

        verify(builds).succeeded(eq(7L), anyString(), anyInt(), anyLong(), anyLong(), anyString(), any());
        verify(builds, never()).failed(anyLong(), anyString(), any());
        verify(builds, never()).aborted(anyLong(), anyString(), any());
        verify(publication, never()).delete(SITE + "/7");
    }

    /**
     * The same while the instance is stopping: the abort path deletes the build's objects, and a build that is
     * already the published site must never reach it.
     */
    @Test
    void runOnce_whenTheHousekeepingFailsWhileStopping_thenThePublishedSiteIsNotDeleted() {
        pending(SITE);
        when(builds.prefixesBeyondRetention(any(), anyInt()))
                .thenAnswer(invocation -> {
                    runner.stopAcceptingBuilds();
                    throw new IllegalStateException("the database went away");
                });

        assertThat(runner.runOnce()).isTrue();

        verify(builds).succeeded(eq(7L), anyString(), anyInt(), anyLong(), anyLong(), anyString(), any());
        verify(builds, never()).aborted(anyLong(), anyString(), any());
        verify(publication, never()).delete(SITE + "/7");
    }

    @Test
    void runOnce_whenRemovingAnObsoleteSiteFails_thenTheBuildStillCounts() {
        pending(SITE);
        when(builds.prefixesBeyondRetention(any(), anyInt())).thenReturn(List.of(SITE + "/3"));
        doThrow(new IllegalStateException("no")).when(publication).delete(SITE + "/3");

        assertThat(runner.runOnce()).isTrue();

        verify(builds).succeeded(eq(7L), anyString(), anyInt(), anyLong(), anyLong(), anyString(), any());
    }

    /**
     * Several parts of a site are built at once, up to the configured bound: a full round of a large landscape
     * is a great many builds, and one after another they pay the fixed cost of a Docusaurus start each while
     * the cores of the container sit idle.
     */
    @Test
    void runOnce_whenSeveralPartsAreOwedABuild_thenTheyAreBuiltTogetherUpToTheBound() {
        withTwoSitesConfigured();
        pendingTwoParts();
        properties.setMaxConcurrentParts(3);

        assertThat(runner.runOnce()).isTrue();

        // Both of them, in one tick, and each under its own lock - two parts never wait for each other.
        verify(builds).start(eq(SHELL), any(), anyString(), any(), any());
        verify(builds).start(eq(PartKey.shellOf("governance")), any(), anyString(), any(), any());
        assertThat(locks.taken).containsExactlyInAnyOrder(
                DocumentationBuildRunner.LOCK_PREFIX + SHELL,
                DocumentationBuildRunner.LOCK_PREFIX + PartKey.shellOf("governance"));
    }

    /**
     * The bound is a memory decision: every concurrent build holds a Docusaurus run in the same container. At
     * one, an instance builds one part at a time - and still builds the next one straight away, because
     * waiting a poll interval between them is idle time and not a memory saving.
     */
    @Test
    void runOnce_whenOnlyOnePartMayBeBuiltAtATime_thenTheyAreBuiltOneAfterAnother() {
        withTwoSitesConfigured();
        pendingTwoParts();
        properties.setMaxConcurrentParts(1);
        Concurrency concurrency = recordConcurrentBuilds();

        assertThat(runner.runOnce()).isTrue();

        verify(builds, times(2)).start(any(), any(), anyString(), any(), any());
        assertThat(concurrency.peak()).isOne();
    }

    /**
     * <b>A slot is refilled as soon as its build is done</b>, rather than when the whole batch is.
     * <p>
     * The parts of a landscape are systems and their sizes differ by a lot, so a batch that waits for its
     * slowest part leaves the other slots empty for most of it. The first part here does not finish until four
     * others have started, which can only happen if the slots freed by the quick ones were filled again.
     */
    @Test
    void runOnce_whenAPartIsSlow_thenTheSlotsFreedByTheQuickOnesAreFilledAgain() {
        pendingParts(SHELL, part("alpha"), part("beta"), part("gamma"), part("delta"));
        properties.setMaxConcurrentParts(3);
        CountDownLatch fourMoreStarted = new CountDownLatch(4);
        blockTheFirstBuildUntil(fourMoreStarted);

        assertThat(runner.runOnce()).isTrue();

        // Not a timeout: the latch was counted down by four builds that started while the first one was still
        // running, and with three slots that is only possible if a freed slot was refilled.
        assertThat(fourMoreStarted.getCount()).isZero();
        verify(builds, times(5)).start(any(), any(), anyString(), any(), any());
    }

    /**
     * <b>A heavy site waits for its slots, and nothing asked for after it overtakes it.</b> Three of four slots
     * are busy when a part of a site of weight 2 comes up: it starts once two are free, and the part asked for
     * after it does not take the one free slot in the meantime - a stream of small parts would starve it.
     * <p>
     * Every build is held until the test releases it, because the order builds reach the generator in is the
     * pool's and not the runner's. The waits that show nothing started are bounded; a runner that let the later
     * part overtake would start it at once.
     */
    @Test
    void runOnce_whenAHeavySiteWaitsForSlots_thenItStartsOnceTheyAreFreeAndIsNotOvertaken() throws Exception {
        SiteProperties configured = new SiteProperties();
        SiteProperties.Site heavy = new SiteProperties.Site();
        heavy.getBuild().setSlots(2);
        configured.setSites(new java.util.LinkedHashMap<>(Map.of(SITE, new SiteProperties.Site(), "heavy", heavy)));
        sites = new DocumentationSites(configured);
        properties.setMaxConcurrentParts(4);
        runner = new DocumentationBuildRunner(requests, builds, sites,
                new SystemSitePartition(NoArchitectureRepository.INSTANCE, new NoCustomDocumentation()), siteBuilder,
                publication, properties, metrics, locks, readiness, searchIndexing, deploymentLinks,
                Clock.fixed(NOW, ZoneOffset.UTC));
        List<BuildRequest> pending = List.of(
                requestedSecondsAgo(part("alpha"), 3), requestedSecondsAgo(part("beta"), 3),
                requestedSecondsAgo(part("gamma"), 3), requestedSecondsAgo(PartKey.of("heavy", "system-x"), 2),
                requestedSecondsAgo(part("delta"), 1));
        when(requests.pending()).thenReturn(pending);
        when(requests.claim(any())).thenAnswer(invocation -> pending.stream()
                .filter(request -> request.part().equals(invocation.getArgument(0))).findFirst());
        HeldBuilds held = new HeldBuilds();
        when(siteBuilder.generate(any())).thenAnswer(invocation -> held.build(invocation.getArgument(0)));

        java.util.concurrent.CompletableFuture<Boolean> pass =
                java.util.concurrent.CompletableFuture.supplyAsync(runner::runOnce);
        try {
            held.awaitStarted("default/system-alpha", "default/system-beta", "default/system-gamma");
            assertThat(held.startsWithin(Duration.ofMillis(300)))
                    .describedAs("one slot is free and the heavy part needs two, so nothing starts").isFalse();

            held.release("default/system-alpha");
            held.awaitStarted("heavy/system-x");
            assertThat(held.startsWithin(Duration.ofMillis(300)))
                    .describedAs("all four slots are taken, so the part asked for later still waits").isFalse();
        } finally {
            held.releaseAll();
        }

        assertThat(pass.get(20, TimeUnit.SECONDS)).isTrue();
        assertThat(held.started.subList(0, 3)).describedAs("the three asked for first, in any order")
                .containsExactlyInAnyOrder("default/system-alpha", "default/system-beta", "default/system-gamma");
        assertThat(held.started.subList(3, 5)).containsExactly("heavy/system-x", "default/system-delta");
        assertThat(held.peak.get()).describedAs("the slots occupied at once, by weight").isEqualTo(4);
        assertThat(metrics.slotsBusy).describedAs("the gauge counts the heavy build's two slots").contains(4);
    }

    /** Builds that wait in the site generator until the test lets them finish, weighed like the runner does. */
    private static final class HeldBuilds {

        private final List<String> started = java.util.Collections.synchronizedList(new ArrayList<>());
        private final java.util.concurrent.BlockingQueue<String> starts =
                new java.util.concurrent.LinkedBlockingQueue<>();
        private final Map<String, CountDownLatch> releases = new java.util.concurrent.ConcurrentHashMap<>();
        private final AtomicInteger busy = new AtomicInteger();
        private final AtomicInteger peak = new AtomicInteger();

        BuiltSite build(PreparedPart prepared) throws InterruptedException {
            String key = prepared.part().key().toString();
            int weight = prepared.part().site().equals("heavy") ? 2 : 1;
            peak.accumulateAndGet(busy.addAndGet(weight), Math::max);
            try {
                started.add(key);
                starts.add(key);
                releaseOf(key).await(20, TimeUnit.SECONDS);
                return new BuiltSite(Path.of("build"), 12, 4096, 900, Map.of());
            } finally {
                busy.addAndGet(-weight);
            }
        }

        void awaitStarted(String... keys) throws InterruptedException {
            for (int i = 0; i < keys.length; i++) {
                String next = starts.poll(20, TimeUnit.SECONDS);
                assertThat(next).describedAs("a build started").isNotNull();
            }
            assertThat(started).contains(keys);
        }

        boolean startsWithin(Duration wait) throws InterruptedException {
            return starts.poll(wait.toMillis(), TimeUnit.MILLISECONDS) != null;
        }

        void release(String key) {
            releaseOf(key).countDown();
        }

        void releaseAll() {
            List.of("default/system-alpha", "default/system-beta", "default/system-gamma", "heavy/system-x",
                    "default/system-delta").forEach(this::release);
        }

        private CountDownLatch releaseOf(String key) {
            return releases.computeIfAbsent(key, any -> new CountDownLatch(1));
        }
    }

    @Test
    void checkSlotWeights_whenASiteWeighsMoreThanTheInstanceHasSlots_thenTheStartupFailsNamingTheSite() {
        SiteProperties configured = new SiteProperties();
        SiteProperties.Site heavy = new SiteProperties.Site();
        heavy.getBuild().setSlots(4);
        configured.setSites(new java.util.LinkedHashMap<>(Map.of("heavy", heavy)));
        properties.setMaxConcurrentParts(3);
        DocumentationBuildRunner refusing = new DocumentationBuildRunner(requests, builds,
                new DocumentationSites(configured),
                new SystemSitePartition(NoArchitectureRepository.INSTANCE, new NoCustomDocumentation()), siteBuilder,
                publication, properties, metrics, locks, readiness, searchIndexing, deploymentLinks,
                Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(refusing::checkSlotWeights)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'heavy'")
                .hasMessageContaining("build.slots");
    }

    @Test
    void checkSlotWeights_whenEverySiteFits_thenTheStartupGoesOn() {
        properties.setMaxConcurrentParts(1);

        runner.checkSlotWeights();

        assertThat(sites.all()).extracting(Site::buildSlots).containsOnly(1);
    }

    private static BuildRequest requestedSecondsAgo(PartKey part, int seconds) {
        return new BuildRequest(part, NOW.minusSeconds(seconds), BuildTrigger.IMPORT, null, false);
    }

    /**
     * Holds the first build in the site generator until the latch is counted down by the four that follow it,
     * and counts it down from each of those. The wait is bounded so that a regression fails the test instead
     * of hanging it.
     */
    private void blockTheFirstBuildUntil(CountDownLatch fourMoreStarted) {
        AtomicBoolean first = new AtomicBoolean(true);
        when(siteBuilder.generate(any())).thenAnswer(invocation -> {
            if (first.compareAndSet(true, false)) {
                fourMoreStarted.await(20, TimeUnit.SECONDS);
            } else {
                fourMoreStarted.countDown();
            }
            return new BuiltSite(Path.of("build"), 12, 4096, 900, Map.of());
        });
    }

    /** How many builds this instance had running at once, at the most. */
    @SuppressWarnings("java:S2925") // a build that takes a moment, so that builds overlap; nothing is awaited
    private Concurrency recordConcurrentBuilds() {
        Concurrency concurrency = new Concurrency();
        when(siteBuilder.generate(any())).thenAnswer(invocation -> {
            concurrency.entered();
            try {
                Thread.sleep(20);
                return new BuiltSite(Path.of("build"), 12, 4096, 900, Map.of());
            } finally {
                concurrency.left();
            }
        });
        return concurrency;
    }

    private static final class Concurrency {

        private final AtomicInteger running = new AtomicInteger();
        private final AtomicInteger peak = new AtomicInteger();

        void entered() {
            peak.accumulateAndGet(running.incrementAndGet(), Math::max);
        }

        void left() {
            running.decrementAndGet();
        }

        int peak() {
            return peak.get();
        }
    }

    /**
     * <b>Whether the slots were used is the one thing no other meter says.</b> Every build of a pass can
     * succeed, in a perfectly normal time, while most of the capacity the container was sized for stood empty.
     */
    @Test
    void runOnce_thenTheBusySlotsAreReportedWhileItRunsAndGivenBackAtTheEnd() {
        withTwoSitesConfigured();
        pendingTwoParts();

        assertThat(runner.runOnce()).isTrue();

        assertThat(metrics.slotsBusy).describedAs("they were used while the pass ran").contains(1)
                .describedAs("and have to be given back at the end of it")
                .last().isEqualTo(0);
        assertThat(metrics.contended).describedAs("nothing was held elsewhere").hasValue(0);
        assertThat(metrics.broken).hasValue(0);
    }

    /** At one slot the numbers have to mean the same thing: the slot is busy while its build runs. */
    @Test
    void runOnce_whenOnlyOnePartMayBeBuiltAtATime_thenTheSlotIsStillReportedAsBusy() {
        withTwoSitesConfigured();
        pendingTwoParts();
        properties.setMaxConcurrentParts(1);

        assertThat(runner.runOnce()).isTrue();

        assertThat(metrics.slotsBusy).containsExactly(1, 0, 1, 0, 0);
    }

    /**
     * A published build says what its part cost; a build the digest skipped says nothing about it. Averaging
     * the skips in is what would make a part that costs three quarters of an hour look cheap.
     */
    @Test
    void runOnce_whenTheContentIsAlreadyPublished_thenNothingIsReportedAboutWhatThePartCost() {
        pending(SITE);
        alreadyPublished("digest-of-now");

        assertThat(runner.runOnce()).isTrue();

        assertThat(metrics.results).containsExactly("skipped:" + SITE + ":UPLOAD");
        assertThat(metrics.partsBuilt).isEmpty();
    }

    /**
     * An Error is the failure this feature invites - a build that runs out of memory - and the row has to end
     * up somewhere terminal all the same: one left RUNNING keeps its workspace and reads as a live build until
     * another pass abandons it, which then costs a full rebuild.
     */
    @Test
    void runOnce_whenTheBuildDiesOnAnError_thenItIsRecordedAsFailedAndTheErrorIsRethrown() {
        pending(SITE);
        when(siteBuilder.generate(any())).thenThrow(new OutOfMemoryError("Java heap space"));

        // The pass turns it into a broken part rather than starting more builds, so runOnce itself returns.
        assertThat(runner.runOnce()).isFalse();

        verify(builds).failed(eq(7L), eq("Java heap space"), any());
        assertThat(metrics.results).containsExactly("failed:" + SITE + ":UPLOAD");
    }

    /** An Error usually carries no message, and an empty failure reason says nothing to whoever reads the row. */
    @Test
    void runOnce_whenTheErrorHasNoMessage_thenItsTypeIsTheFailureReason() {
        pending(SITE);
        when(siteBuilder.generate(any())).thenThrow(new OutOfMemoryError());

        runner.runOnce();

        verify(builds).failed(eq(7L), eq("OutOfMemoryError"), any());
    }

    /**
     * The slots are given back however the pass ended. A read that throws in the middle of one propagates out
     * of the drain, and the gauge would otherwise keep the value it had while this instance sits idle.
     */
    @Test
    void runOnce_whenTheDrainThrows_thenTheSlotsAreStillGivenBack() {
        properties.setMaxConcurrentParts(1);
        pending(SITE);
        // The second read of what is owed: the first fills the queue, and the refill after the build throws.
        when(requests.pending())
                .thenReturn(List.of(new BuildRequest(SHELL, NOW, BuildTrigger.UPLOAD, null, false)))
                .thenThrow(new IllegalStateException("no connection"));

        assertThatThrownBy(runner::runOnce).isInstanceOf(IllegalStateException.class);

        assertThat(metrics.slotsBusy).last().isEqualTo(0);
    }

    /**
     * The other half of the skip: the objects have to still be there. A publication the retention removed the
     * files of is served by nothing, so its part is built again however unchanged its content is.
     */
    @Test
    void runOnce_whenThePublishedBuildHasNoObjectsLeft_thenItIsBuiltAgainDespiteTheDigest() {
        pending(SITE);
        DocumentationBuild swept = new DocumentationBuild(3L, SITE, SitePart.SHELL, BuildTrigger.IMPORT,
                BuildState.SUCCEEDED, NOW, NOW, "test", null, 12, 4096, 900, null, "digest-of-now");
        when(builds.published(SHELL)).thenReturn(Optional.of(swept));

        assertThat(runner.runOnce()).isTrue();

        assertThat(metrics.results).containsExactly("succeeded:" + SITE + ":UPLOAD");
        verify(builds, never()).skipped(anyLong(), any());
    }

    /**
     * A part nothing was ever published for is built, however its content hashes. It is a system that has just
     * joined the landscape: the digest it is compared with is that part's own publication, and there is none.
     * Another part publishing the same digest is no reason to skip it.
     */
    @Test
    void runOnce_whenAPartWasNeverPublished_thenItIsBuiltWhateverItsDigest() {
        PartKey joined = part("returns");
        pendingParts(joined);
        alreadyPublished("digest-of-now");

        assertThat(runner.runOnce()).isTrue();

        assertThat(metrics.partsBuilt).containsExactly(SITE + "/system-returns");
        verify(builds, never()).skipped(anyLong(), any());
    }

    /**
     * A build somebody asked for by hand is never skipped, and the reason it is the <b>request</b> that says so
     * rather than its trigger is this: two asks for one part are one row, and that row keeps the trigger that
     * asked first. Reading the trigger meant a forced publication was skipped for exactly the parts the hourly
     * import had already asked for - most of them, most of the hour.
     */
    @Test
    void runOnce_whenTheRequestWasForcedAndTheContentIsPublished_thenItIsBuiltAnyway() {
        // What an import asked for, then forced: the trigger is still the import's, the force is the
        // operator's.
        BuildRequest forced = new BuildRequest(SHELL, NOW, BuildTrigger.IMPORT, null, true);
        when(requests.pending()).thenReturn(List.of(forced));
        when(requests.claim(SHELL)).thenReturn(Optional.of(forced));
        alreadyPublished("digest-of-now");

        assertThat(runner.runOnce()).isTrue();

        assertThat(metrics.results).containsExactly("succeeded:" + SITE + ":IMPORT");
        assertThat(metrics.partsBuilt).containsExactly(SITE + "/" + SitePart.SHELL);
    }

    @Test
    void runOnce_whenAPartIsPublished_thenWhatItCostIsReportedForThatPart() {
        pending(PartKey.of(SITE, "system-orders"));

        assertThat(runner.runOnce()).isTrue();

        assertThat(metrics.partsBuilt).containsExactly(SITE + "/system-orders");
    }

    /** The webhook-to-publication metric: from the first webhook call the build serves until it was published. */
    @Test
    void runOnce_whenABuildServingAWebhookCallIsPublished_thenTheTimeSinceTheCallIsReported() {
        claimable(new BuildRequest(SHELL, NOW, BuildTrigger.IMPORT, null, false, NOW.minusSeconds(95)));

        assertThat(runner.runOnce()).isTrue();

        assertThat(metrics.publishedAfterNotification).containsExactly(SITE + "=PT1M35S");
    }

    /** A call whose build published nothing new is not a sample: the reader waited for nothing. */
    @Test
    void runOnce_whenABuildServingAWebhookCallIsSkippedByItsDigest_thenNothingIsReported() {
        claimable(new BuildRequest(SHELL, NOW, BuildTrigger.IMPORT, null, false, NOW.minusSeconds(95)));
        alreadyPublished("digest-of-now");

        assertThat(runner.runOnce()).isTrue();

        assertThat(metrics.results).containsExactly("skipped:" + SITE + ":IMPORT");
        assertThat(metrics.publishedAfterNotification).isEmpty();
    }

    @Test
    void runOnce_whenABuildNoWebhookCallAskedForIsPublished_thenNothingIsReported() {
        claimable(new BuildRequest(SHELL, NOW, BuildTrigger.IMPORT, null, false));

        assertThat(runner.runOnce()).isTrue();

        assertThat(metrics.results).containsExactly("succeeded:" + SITE + ":IMPORT");
        assertThat(metrics.publishedAfterNotification).isEmpty();
    }

    private void claimable(BuildRequest request) {
        when(requests.pending()).thenReturn(List.of(request));
        when(requests.claim(request.part())).thenReturn(Optional.of(request));
    }

    /**
     * The build inherits the publication of the request it claimed, which is what carries the identifier from
     * the ask onto the rows the wall clock is read off.
     */
    @Test
    void runOnce_whenTheRequestIsPartOfAPublication_thenTheBuildIsToo() {
        Publication askedFor = Publication.askedAt(NOW);
        BuildRequest request = new BuildRequest(SHELL, NOW, BuildTrigger.MANUAL, askedFor, true);
        when(requests.pending()).thenReturn(List.of(request));
        when(requests.claim(SHELL)).thenReturn(Optional.of(request));

        assertThat(runner.runOnce()).isTrue();

        verify(builds).start(eq(SHELL), any(), anyString(), any(), eq(askedFor));
    }

    /** A pass that lost every part to another instance says so, rather than looking like a pass with no work. */
    @Test
    void runOnce_whenEveryPartIsBeingBuiltElsewhere_thenThePassReportsTheContention() {
        withTwoSitesConfigured();
        pendingTwoParts();
        locks.setRefuse(true);

        assertThat(runner.runOnce()).isFalse();

        assertThat(metrics.contended).describedAs("both parts, counted as each was settled").hasValue(2);
    }

    @Test
    void runOnce_thenTheLockIsLeasedForTheConfiguredLeaseAndNotForTheBuild() {
        pending(SITE);
        properties.setTimeout(Duration.ofMinutes(20));
        properties.setLockLease(Duration.ofMinutes(2));

        runner.runOnce();

        // Two minutes for a build that may take twenty: the lock is extended while the build runs, so the
        // lease sizes how long a killed instance blocks its site rather than how long a build may take. That it
        // is released the moment the build is over is the adapter's doing, and is asserted there.
        assertThat(locks.leases).containsExactly(Duration.ofMinutes(2));
    }

    /**
     * Two parts of one site owed a build at once, which is what a reconcile pass leaves behind.
     * <p>
     * The site of these tests has no architecture repository, so its partition produces one part - the shell.
     * A second part is therefore made up here: what the runner does with several is about the tick, not about
     * the axis.
     */
    private void pendingTwoParts() {
        BuildRequest shell = new BuildRequest(SHELL, NOW, BuildTrigger.IMPORT, null, false);
        BuildRequest second = new BuildRequest(PartKey.shellOf("governance"), NOW, BuildTrigger.IMPORT, null,
                false);
        when(requests.pending()).thenReturn(List.of(shell, second));
        when(requests.claim(any())).thenAnswer(invocation ->
                Optional.of(SHELL.equals(invocation.getArgument(0)) ? shell : second));
    }

    private void pending(String site) {
        pending(PartKey.shellOf(site));
    }

    /**
     * What is being served for the shell part: a build that succeeded, with the digest given. A build whose
     * content hashes to it is the skip path.
     */
    private void alreadyPublished(String digest) {
        DocumentationBuild published = new DocumentationBuild(3L, SITE, SitePart.SHELL, BuildTrigger.IMPORT,
                BuildState.SUCCEEDED, NOW, NOW, "test", SITE + "/3", 12, 4096, 900, null, digest);
        when(builds.published(SHELL)).thenReturn(Optional.of(published));
    }

    /** A part of the default site named after a system, which the partition resolves without a model. */
    private static PartKey part(String system) {
        return PartKey.of(SITE, "system-" + system);
    }

    private void pendingParts(PartKey... parts) {
        List<BuildRequest> pending = java.util.Arrays.stream(parts)
                .map(part -> new BuildRequest(part, NOW, BuildTrigger.IMPORT, null, false))
                .toList();
        when(requests.pending()).thenReturn(pending);
        when(requests.claim(any())).thenAnswer(invocation -> pending.stream()
                .filter(request -> request.part().equals(invocation.getArgument(0)))
                .findFirst());
    }

    private void pending(PartKey part) {
        BuildRequest request = new BuildRequest(part, NOW, BuildTrigger.UPLOAD, null, false);
        when(requests.pending()).thenReturn(List.of(request));
        when(requests.claim(part)).thenReturn(Optional.of(request));
    }

    private void abandons(String site, DocumentationBuild... running) {
        when(builds.abandonRunning(eq(PartKey.shellOf(site)), any()))
                .thenReturn(java.util.Arrays.stream(running).map(build -> build.abandonedAt(NOW)).toList());
    }

    private static DocumentationBuild build(long id, BuildState state) {
        return build(id, state, BuildTrigger.UPLOAD);
    }

    private static DocumentationBuild build(long id, BuildState state, BuildTrigger trigger) {
        return new DocumentationBuild(id, SITE, SitePart.SHELL, trigger, state, NOW, null, "test", null, 0, 0, 0, null, null);
    }

    /**
     * An instance with no architecture repository, so that a site is never held back for want of a model. What
     * holding one back does is {@link ArchitectureModelReadinessTest}'s business.
     */
    private enum NoArchitectureRepository implements ch.admin.bit.jeap.doc.domain.port.ArchitectureModelSource {

        INSTANCE;

        @Override
        public boolean isConfiguredFor(String environment) {
            return false;
        }

        @Override
        public java.util.Optional<String> sourceUrlOf(String environment) {
            return java.util.Optional.empty();
        }

        @Override
        public java.util.Optional<Instant> lastSuccessfulImportAt(String environment) {
            return java.util.Optional.empty();
        }

        @Override
        public ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureSnapshot read(String environment) {
            return ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureSnapshot.empty();
        }

        @Override
        public java.util.List<String> systemSlugsOf(String environment) {
            return java.util.List.of();
        }
    }

    private static class RecordingExclusiveWork implements ch.admin.bit.jeap.doc.domain.port.ExclusiveWork {

        // Synchronized: a pass takes the locks of the parts it builds at once, from its own threads.
        private final List<String> taken = java.util.Collections.synchronizedList(new ArrayList<>());
        private final List<Duration> leases = java.util.Collections.synchronizedList(new ArrayList<>());
        private volatile boolean refuse;

        void setRefuse(boolean refuse) {
            this.refuse = refuse;
        }

        @Override
        public <T> Optional<T> underLock(String name, Duration lease, java.util.function.Supplier<T> work) {
            leases.add(lease);
            if (refuse) {
                return Optional.empty();
            }
            taken.add(name);
            return Optional.ofNullable(work.get());
        }
    }

}
