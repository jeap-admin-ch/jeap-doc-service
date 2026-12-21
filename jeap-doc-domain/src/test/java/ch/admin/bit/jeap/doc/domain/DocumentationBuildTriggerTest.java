package ch.admin.bit.jeap.doc.domain;

import ch.admin.bit.jeap.doc.domain.architecture.imports.ImportScope;
import ch.admin.bit.jeap.doc.domain.content.DeploymentLogContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportScope;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssues;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceRef;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogActiveProjects;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSystems;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository;
import ch.admin.bit.jeap.doc.domain.port.PublishedPart;
import ch.admin.bit.jeap.doc.domain.content.ContentSource;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.content.StaticSiteContent;
import ch.admin.bit.jeap.doc.domain.content.SystemDocumentationContent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * The one way to ask for documentation to be published.
 * <p>
 * Everything that wants a rebuild comes through here, which is what makes the collapsing rule cover all of it.
 * What this asserts is that nothing gets past it, that a trigger naming a <i>thing</i> reaches the part that
 * carries it, and that a site which does not want to be published on upload is not.
 */
@ExtendWith(MockitoExtension.class)
class DocumentationBuildTriggerTest {

    private static final Instant NOW = Instant.parse("2026-08-27T09:00:00Z");
    private static final PartKey ORDERS = PartKey.of(Site.DEFAULT_SITE, "system-orders");
    private static final PartKey SHELL = PartKey.shellOf(Site.DEFAULT_SITE);
    private static final String DEPLOYMENTS = "deployments";

    @Mock
    private DocumentationBuildRequestRepository requests;
    @Mock
    private DocumentationBuildPickup pickup;
    @Mock
    private DocumentationBuildRepository builds;

    private DocumentationBuildTrigger trigger;
    /** Over a landscape that has the systems the uploads below are for. */
    private DocumentationBuildTrigger uploading;
    private RecordingBuildMetrics metrics;

    @BeforeEach
    void setUp() {
        metrics = new RecordingBuildMetrics();
        trigger = triggerFor(new SiteProperties());
        uploading = triggerFor(new SiteProperties(), landscapeOf("orders", "orders-intake"));
    }

    /**
     * An upload names a system and no environment. The part that carries that system in every environment is
     * asked for, and the shell with it: the systems index changes when a system is documented for the first
     * time.
     */
    @Test
    void requestBecauseOfUpload_thenThePartOfThatSystemAndTheShellAreAskedFor() {
        uploading.requestBecauseOfUpload(Site.DEFAULT_SITE, "ORDERS");

        verify(requests).requestAll(eq(List.of(SHELL, ORDERS)), eq(BuildTrigger.UPLOAD), eq(NOW), any(),
                eq(false));
    }

    /**
     * After the last set of a system is removed, the site may no longer have its part. Only the shell is asked
     * for then: building a part with no content fails, and the shell has to drop the system from its index.
     */
    @Test
    void requestBecauseOfUpload_whenTheSiteNoLongerHasTheSystem_thenOnlyTheShellIsAskedFor() {
        trigger.requestBecauseOfUpload(Site.DEFAULT_SITE, "ORDERS");

        verify(requests).requestAll(eq(List.of(SHELL)), eq(BuildTrigger.UPLOAD), eq(NOW), isNull(), eq(false));
    }

    /** The name is slugged the way the generator slugs it, so an upload reaches the part that holds its pages. */
    @Test
    void requestBecauseOfUpload_thenTheSystemNameIsSluggedTheWayThePathIs() {
        uploading.requestBecauseOfUpload(Site.DEFAULT_SITE, "Orders Intake");

        verify(requests).requestAll(eq(List.of(SHELL, PartKey.of(Site.DEFAULT_SITE, "system-orders-intake"))),
                eq(BuildTrigger.UPLOAD), eq(NOW), isNull(), eq(false));
    }

    /**
     * <b>The import asks for the whole site.</b> Which of its systems moved is not asked: a part is one
     * system, and a part whose content has not moved is not generated - so the price of not knowing is the
     * content of every part, and not a site rebuilt.
     */
    @Test
    void requestBecauseTheArchitectureWasImported_thenEveryPartOfTheSiteIsAskedFor() {
        DocumentationBuildTrigger documented = triggerFor(new SiteProperties(), landscapeOf("orders", "tariffs"));

        int parts = documented.requestBecauseTheArchitectureWasImported("dev");

        assertThat(parts).isEqualTo(3);
        // One ask for the lot: the parts of a publication have to become owed in one transaction.
        ArgumentCaptor<List<PartKey>> asked = ArgumentCaptor.captor();
        verify(requests).requestAll(asked.capture(), eq(BuildTrigger.IMPORT), eq(NOW), any(), eq(false));
        assertThat(asked.getValue()).containsExactlyInAnyOrder(SHELL, ORDERS,
                PartKey.of(Site.DEFAULT_SITE, "system-tariffs"));
        // The gauge that answers "how many builds did that import set off".
        assertThat(metrics.triggered).containsExactly(Site.DEFAULT_SITE + ":IMPORT:3");
    }

    /**
     * An environment is not a site's own - one landscape can be documented by several sites - so every site
     * that has it is asked, and each of them reports what it asked for.
     */
    @Test
    void requestBecauseTheArchitectureWasImported_whenTwoSitesHaveThatEnvironment_thenBothAreAskedFor() {
        DocumentationBuildTrigger both = triggerFor(propertiesOf(Map.of(
                Site.DEFAULT_SITE, new SiteProperties.Site(), "governance", new SiteProperties.Site())),
                landscapeOf("orders", "tariffs"));

        assertThat(both.requestBecauseTheArchitectureWasImported("dev"))
                .describedAs("every part of both sites")
                .isEqualTo(6);
        // One ask per site, each carrying that site's parts.
        ArgumentCaptor<List<PartKey>> asked = ArgumentCaptor.captor();
        verify(requests, times(2)).requestAll(asked.capture(), eq(BuildTrigger.IMPORT), eq(NOW), any(),
                eq(false));
        assertThat(asked.getAllValues().stream().flatMap(List::stream))
                .contains(ORDERS, PartKey.of("governance", "system-orders"));
    }

    /** A scheduled round asks for the shell and the systems it changed, and that is no publication. */
    @Test
    void requestBecauseTheArchitectureWasImported_whenTheRoundNamesSystems_thenTheShellAndTheirPartsAreAskedFor() {
        DocumentationBuildTrigger documented = triggerFor(new SiteProperties(), landscapeOf("orders", "tariffs"));

        int parts = documented.requestBecauseTheArchitectureWasImported(
                Map.of("dev", ImportScope.ofSystems(List.of("ORDERS"))));

        assertThat(parts).isEqualTo(2);
        verify(requests).requestAll(eq(List.of(SHELL, ORDERS)), eq(BuildTrigger.IMPORT), eq(NOW), isNull(),
                eq(false));
    }

    /** A round that changed a whole environment asks for every part, as a publication. */
    @Test
    void requestBecauseTheArchitectureWasImported_whenTheRoundChangedTheWholeEnvironment_thenEveryPartIsAskedFor() {
        DocumentationBuildTrigger documented = triggerFor(new SiteProperties(), landscapeOf("orders", "tariffs"));

        int parts = documented.requestBecauseTheArchitectureWasImported(Map.of("dev", ImportScope.everything()));

        assertThat(parts).isEqualTo(3);
        verify(requests).requestAll(any(), eq(BuildTrigger.IMPORT), eq(NOW), notNull(), eq(false));
    }

    /** A system the site no longer has leaves only the shell to drop it. */
    @Test
    void requestBecauseTheArchitectureWasImported_whenTheRoundNamesASystemTheSiteNoLongerHas_thenOnlyTheShell() {
        DocumentationBuildTrigger documented = triggerFor(new SiteProperties(), landscapeOf("orders", "tariffs"));

        documented.requestBecauseTheArchitectureWasImported(Map.of("dev", ImportScope.ofSystems(List.of("shipping"))));

        verify(requests).requestAll(eq(List.of(SHELL)), eq(BuildTrigger.IMPORT), eq(NOW), isNull(), eq(false));
    }

    /** A round in which no environment of the site changed asks that site for nothing. */
    @Test
    void requestBecauseTheArchitectureWasImported_whenTheRoundChangedNothingOfTheSite_thenNothingIsAskedFor() {
        DocumentationBuildTrigger documented = triggerFor(new SiteProperties(), landscapeOf("orders", "tariffs"));

        assertThat(documented.requestBecauseTheArchitectureWasImported(
                Map.of("another-environment", ImportScope.everything()))).isZero();
        verifyNoInteractions(requests);
    }

    /** A landscape of an environment no site has is imported all the same, and asks for nothing. */
    @Test
    void requestBecauseTheArchitectureWasImported_whenNoSiteHasThatEnvironment_thenNothingIsAskedFor() {
        assertThat(trigger.requestBecauseTheArchitectureWasImported("an-environment-nobody-documents")).isZero();

        verify(requests, never()).requestAll(any(), any(), any(), any(), anyBoolean());
    }

    /**
     * A site published on a schedule only says so, and an upload to it must not start a build - otherwise the
     * setting would do nothing at all.
     */
    @Test
    void requestBecauseOfUpload_whenTheSiteIsNotPublishedOnUpload_thenNothingIsAskedFor() {
        SiteProperties.Site configured = new SiteProperties.Site();
        configured.setPublishOnUpload(false);
        DocumentationBuildTrigger quiet = triggerFor(propertiesOf(Map.of(Site.DEFAULT_SITE, configured)));

        quiet.requestBecauseOfUpload(Site.DEFAULT_SITE, "orders");

        verify(requests, never()).requestAll(any(), any(), any(), any(), anyBoolean());
    }

    /**
     * An upload naming a site nobody configured is rejected before it gets here; if one ever did, it must not
     * create a request for a site that will never be found again.
     */
    @Test
    void requestBecauseOfUpload_whenTheSiteIsNotConfigured_thenNothingIsAskedFor() {
        trigger.requestBecauseOfUpload("a-site-nobody-configured", "orders");

        verify(requests, never()).requestAll(any(), any(), any(), any(), anyBoolean());
    }

    /** A system whose name yields no slug documents nothing, so nothing is asked for. */
    @Test
    void requestBecauseOfUpload_whenTheSystemNameYieldsNoSlug_thenNothingIsAskedFor() {
        trigger.requestBecauseOfUpload(Site.DEFAULT_SITE, "***");

        verify(requests, never()).requestAll(any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void requestBecauseAnOperatorAsked_thenThePartIsAskedForAndTheRequestIsReported() {
        when(requests.request(eq(SHELL), eq(BuildTrigger.MANUAL), eq(NOW), isNull(), eq(true))).thenReturn(true);
        when(requests.pending()).thenReturn(List.of(new BuildRequest(SHELL, NOW, BuildTrigger.MANUAL, null, true)));

        BuildRequestOutcome outcome = trigger.requestBecauseAnOperatorAsked(SHELL);

        assertThat(outcome.created()).isTrue();
        assertThat(outcome.request().requestedAt()).isEqualTo(NOW);
        assertThat(outcome.request().trigger()).isEqualTo(BuildTrigger.MANUAL);
    }

    /**
     * The collapsing rule holds for this trigger like for every other: the ask joins the request that stands,
     * and the answer says so - with the <i>earlier</i> request's timestamp, which is when the build will happen.
     */
    @Test
    void requestBecauseAnOperatorAsked_whenABuildIsAlreadyPending_thenItJoinsIt() {
        Instant earlier = NOW.minusSeconds(45);
        when(requests.request(eq(SHELL), eq(BuildTrigger.MANUAL), eq(NOW), isNull(), eq(true))).thenReturn(false);
        when(requests.pending()).thenReturn(List.of(new BuildRequest(SHELL, earlier, BuildTrigger.UPLOAD, null, false)));

        BuildRequestOutcome outcome = trigger.requestBecauseAnOperatorAsked(SHELL);

        assertThat(outcome.created()).isFalse();
        assertThat(outcome.request().requestedAt()).isEqualTo(earlier);
        assertThat(outcome.request().trigger()).isEqualTo(BuildTrigger.UPLOAD);
    }

    /**
     * A request pending for another part of the same site is not this part's, and the outcome must not report
     * it: two parts are built independently, and joining the wrong request would say a build is coming when
     * none is.
     */
    @Test
    void requestBecauseAnOperatorAsked_whenAnotherPartHasARequestPending_thenItIsNotReported() {
        when(requests.request(eq(SHELL), eq(BuildTrigger.MANUAL), eq(NOW), isNull(), eq(true))).thenReturn(true);
        when(requests.pending()).thenReturn(List.of(new BuildRequest(ORDERS, NOW, BuildTrigger.UPLOAD, null, false)));

        assertThat(trigger.requestBecauseAnOperatorAsked(SHELL).request()).isNull();
    }

    /**
     * The runner polls, so a request can be claimed between the ask and the read of it. That is a build that has
     * already started, and the outcome says the request is no longer pending rather than inventing one.
     */
    @Test
    void requestBecauseAnOperatorAsked_whenTheRunnerClaimedItInTheMeantime_thenNoStandingRequest() {
        when(requests.request(eq(SHELL), eq(BuildTrigger.MANUAL), eq(NOW), isNull(), eq(true))).thenReturn(true);
        when(requests.pending()).thenReturn(List.of());

        BuildRequestOutcome outcome = trigger.requestBecauseAnOperatorAsked(SHELL);

        assertThat(outcome.created()).isTrue();
        assertThat(outcome.request()).isNull();
    }

    /**
     * A site published only when something is uploaded to it is exactly the site somebody has to be able to
     * publish by hand - so unlike the upload trigger, this one does not ask whether the site wants it.
     */
    @Test
    void requestBecauseAnOperatorAsked_whenTheSiteIsNotPublishedOnUpload_thenItIsStillAskedFor() {
        SiteProperties.Site configured = new SiteProperties.Site();
        configured.setPublishOnUpload(false);
        DocumentationBuildTrigger quiet = triggerFor(propertiesOf(Map.of(Site.DEFAULT_SITE, configured)));

        quiet.requestBecauseAnOperatorAsked(SHELL);

        verify(requests).request(eq(SHELL), eq(BuildTrigger.MANUAL), eq(NOW), any(), eq(true));
    }

    /**
     * The instance that took the trigger looks at once, instead of waiting up to a poll interval to find out
     * what it already knows. One wake-up for the whole burst - see {@link DocumentationBuildPickup}.
     */
    @Test
    void requestBecauseOfUpload_thenThisInstanceIsAskedToLookNow() {
        uploading.requestBecauseOfUpload(Site.DEFAULT_SITE, "ORDERS");

        verify(pickup).whenAskedFor();
    }

    @Test
    void requestBecauseAnOperatorAsked_thenThisInstanceIsAskedToLookNow() {
        trigger.requestBecauseAnOperatorAsked(SHELL);

        verify(pickup).whenAskedFor();
    }

    /**
     * <b>Every part of one ask carries the same publication identifier.</b> It is what makes the wall clock of
     * a full publication measurable at all: its parts are built on several instances, so no single one of them
     * knows when the last of them finished.
     */
    @Test
    void requestEveryPart_thenEveryPartCarriesTheSamePublication() {
        DocumentationBuildTrigger ofALandscape = triggerFor(new SiteProperties(),
                landscapeOf("orders", "shipping"));

        ofALandscape.requestEveryPart(Site.DEFAULT_SITE);

        ArgumentCaptor<Publication> publication = ArgumentCaptor.forClass(Publication.class);
        ArgumentCaptor<List<PartKey>> asked = ArgumentCaptor.captor();
        verify(requests).requestAll(asked.capture(), any(), any(), publication.capture(), anyBoolean());
        assertThat(asked.getValue()).describedAs("every part of the site").hasSize(3);
        assertThat(publication.getValue().requestedAt()).isEqualTo(NOW);
    }

    /** Two asks are two publications, or the wall clock of one would be the elapsed time of both. */
    @Test
    void requestEveryPart_whenAskedTwice_thenTheTwoAsksAreDifferentPublications() {
        trigger.requestEveryPart(Site.DEFAULT_SITE);
        trigger.requestEveryPart(Site.DEFAULT_SITE);

        ArgumentCaptor<Publication> publication = ArgumentCaptor.forClass(Publication.class);
        verify(requests, times(2)).requestAll(any(), any(), any(), publication.capture(), anyBoolean());
        assertThat(publication.getAllValues().get(0).id())
                .isNotEqualTo(publication.getAllValues().get(1).id());
    }

    /** An upload asks for one system, and that is not a publication. */
    @Test
    void requestBecauseOfUpload_thenTheRequestIsPartOfNoPublication() {
        uploading.requestBecauseOfUpload(Site.DEFAULT_SITE, "ORDERS");

        verify(requests).requestAll(eq(List.of(SHELL, ORDERS)), eq(BuildTrigger.UPLOAD), eq(NOW), isNull(),
                eq(false));
    }

    /** The import publishes the whole site, so it is a publication like a forced build. */
    @Test
    void requestBecauseTheArchitectureWasImported_thenThePartsCarryOnePublication() {
        DocumentationBuildTrigger ofALandscape = triggerFor(new SiteProperties(),
                landscapeOf("orders", "shipping"));

        ofALandscape.requestBecauseTheArchitectureWasImported("dev");

        ArgumentCaptor<Publication> publication = ArgumentCaptor.forClass(Publication.class);
        verify(requests).requestAll(any(), any(), any(), publication.capture(), anyBoolean());
        assertThat(publication.getValue().id()).isNotNull();
    }

    /**
     * The site an import publishes is left to the import: asking for it here would ask for one landscape
     * twice, an hour apart from itself.
     */
    @Test
    void requestBecauseNothingElsePublishesTheSite_whenAnImportPublishesIt_thenNothingIsAskedFor() {
        DocumentationBuildTrigger ofAnImportedSite = triggerFor(new SiteProperties(),
                landscapeOf("orders", "shipping"));

        assertThat(ofAnImportedSite.requestBecauseNothingElsePublishesTheSite()).isZero();

        verify(requests, never()).requestAll(any(), any(), any(), any(), anyBoolean());
        verify(pickup, never()).whenAskedFor();
    }

    /**
     * A site with no architecture repository has no import to publish it, so the reconcile asks for every part
     * of it. Not forced: what this exists for is a content change nobody asks about - the service version is
     * in the digest - and a part whose content really has not moved is still skipped.
     */
    @Test
    void requestBecauseNothingElsePublishesTheSite_whenNoImportPublishesIt_thenEveryPartIsAskedFor() {
        DocumentationBuildTrigger ofASiteNobodyImportsFor = triggerFor(new SiteProperties());

        assertThat(ofASiteNobodyImportsFor.requestBecauseNothingElsePublishesTheSite()).isEqualTo(1);

        verify(requests).requestAll(eq(List.of(PartKey.shellOf(Site.DEFAULT_SITE))),
                eq(BuildTrigger.SCHEDULE), any(), any(Publication.class), eq(false));
        verify(pickup).whenAskedFor();
        assertThat(metrics.triggered).containsExactly(Site.DEFAULT_SITE + ":SCHEDULE:1");
    }

    /**
     * The content of a static site does not come from the architecture model, so an import asks for none of it
     * - and the reconcile does, since nothing else publishes it.
     */
    @Test
    void requestBecauseTheArchitectureWasImported_whenASiteIsStatic_thenItIsLeftToTheReconcile() {
        SiteProperties.Site handbook = new SiteProperties.Site();
        handbook.setPerEnvironment(false);
        handbook.setContent(StaticSiteContent.SOURCE_ID);
        DocumentationBuildTrigger withAHandbook = triggerFor(propertiesOf(Map.of(
                Site.DEFAULT_SITE, new SiteProperties.Site(), "handbook", handbook)), landscapeOf("orders"));

        withAHandbook.requestBecauseTheArchitectureWasImported("dev");
        int reconciled = withAHandbook.requestBecauseNothingElsePublishesTheSite();

        ArgumentCaptor<List<PartKey>> asked = ArgumentCaptor.captor();
        verify(requests).requestAll(asked.capture(), eq(BuildTrigger.IMPORT), eq(NOW), any(), eq(false));
        assertThat(asked.getValue()).allMatch(part -> part.site().equals(Site.DEFAULT_SITE));
        assertThat(reconciled).isOne();
        verify(requests).requestAll(eq(List.of(PartKey.shellOf("handbook"))), eq(BuildTrigger.SCHEDULE), any(),
                any(Publication.class), eq(false));
    }

    /** A static site's tree is uploaded for the site, which is one part: its shell is asked for, once. */
    @Test
    void requestBecauseOfUpload_whenTheSiteIsStatic_thenItsShellIsAskedFor() {
        SiteProperties.Site handbook = new SiteProperties.Site();
        handbook.setPerEnvironment(false);
        handbook.setContent(StaticSiteContent.SOURCE_ID);
        DocumentationBuildTrigger withAHandbook = triggerFor(propertiesOf(Map.of("handbook", handbook)));

        withAHandbook.requestBecauseOfUpload("handbook", null);

        verify(requests).requestAll(eq(List.of(PartKey.shellOf("handbook"))), eq(BuildTrigger.UPLOAD), any(), any(),
                eq(false));
    }

    /** Fifty parts asked for, and one wake-up: a pass reads what is owed for itself. */
    @Test
    void requestEveryPart_thenThisInstanceIsAskedToLookOnceAndNotOncePerPart() {
        DocumentationBuildTrigger ofALandscape = triggerFor(new SiteProperties(),
                landscapeOf("orders", "shipping", "billing"));

        List<SitePart> asked = ofALandscape.requestEveryPart(Site.DEFAULT_SITE);

        assertThat(asked).hasSize(4);
        verify(pickup, times(1)).whenAskedFor();
    }

    /**
     * There is no environment to ask for, unlike the architecture import: the Governance Service is read once
     * per instance, so every site this content source publishes is asked for at once.
     */
    @Test
    void requestBecauseTheGovernanceWasImported_thenEveryPartOfTheGovernanceSiteIsAskedFor() {
        DocumentationBuildTrigger withGovernance = triggerFor(propertiesOf(Map.of("governance",
                governanceSite())), new FakeGovernanceContent());

        int parts = withGovernance.requestBecauseTheGovernanceWasImported();

        assertThat(parts).isOne();
        verify(requests).requestAll(eq(List.of(PartKey.shellOf("governance"))), eq(BuildTrigger.IMPORT), eq(NOW),
                any(), eq(false));
        assertThat(metrics.triggered).containsExactly("governance:IMPORT:1");
    }

    /** A site the architecture import does not feed and the governance import does not feed either. */
    @Test
    void requestBecauseTheGovernanceWasImported_whenNoSiteHasThatContent_thenNothingIsAskedFor() {
        assertThat(trigger.requestBecauseTheGovernanceWasImported()).isZero();

        verify(requests, never()).requestAll(any(), any(), any(), any(), anyBoolean());
    }

    /**
     * A governance site has no environment, unlike one an architecture repository feeds - so excluding it from
     * the reconcile schedule cannot be the environment check the architecture import uses; it is the content
     * source alone that decides.
     */
    @Test
    void requestBecauseNothingElsePublishesTheSite_whenAGovernanceSiteExists_thenItIsLeftToTheImport() {
        DocumentationBuildTrigger withGovernance = triggerFor(propertiesOf(Map.of("governance",
                governanceSite())), new FakeGovernanceContent());

        assertThat(withGovernance.requestBecauseNothingElsePublishesTheSite()).isZero();

        verify(requests, never()).requestAll(any(), any(), any(), any(), anyBoolean());
    }

    /** The hourly and the full import ask for every part: the lists move with the time, whatever was imported. */
    @Test
    void requestBecauseTheDeploymentLogWasReconciled_thenEveryPartOfTheDeploymentsSiteIsAskedFor() {
        DocumentationBuildTrigger withDeployments = triggerFor(propertiesOf(Map.of(DEPLOYMENTS,
                deploymentsSite())), deploymentLog());

        int parts = withDeployments.requestBecauseTheDeploymentLogWasReconciled();

        assertThat(parts).isEqualTo(5);
        verify(requests).requestAll(eq(List.of(PartKey.shellOf(DEPLOYMENTS), PartKey.of(DEPLOYMENTS, "system-orders"),
                        PartKey.of(DEPLOYMENTS, "system-shipping"), PartKey.of(DEPLOYMENTS, "changes-ship"),
                        PartKey.of(DEPLOYMENTS, "changes-shop"))), eq(BuildTrigger.IMPORT), eq(NOW), notNull(),
                eq(false));
        assertThat(metrics.triggered).containsExactly("deployments:IMPORT:5");
    }

    /**
     * <b>A webhook call asks for what it changed</b>: the shell, its system's part and the parts of the Jira
     * projects its changelog names, and no other part. The request carries when the call was received, where the
     * webhook-to-publication metric starts.
     */
    @Test
    void requestBecauseTheDeploymentLogWasImported_thenTheShellAndThePartsOfTheScopeAreAskedFor() {
        DocumentationBuildTrigger withDeployments = triggerFor(propertiesOf(Map.of(DEPLOYMENTS,
                deploymentsSite())), deploymentLog());
        everyPartPublished();
        Instant notifiedAt = NOW.minusSeconds(40);

        int parts = withDeployments.requestBecauseTheDeploymentLogWasImported(scope("ORDERS", Set.of("SHOP"))
                .notifiedAt(notifiedAt));

        assertThat(parts).isEqualTo(3);
        verify(requests).requestAll(eq(List.of(PartKey.shellOf(DEPLOYMENTS), PartKey.of(DEPLOYMENTS, "system-orders"),
                        PartKey.of(DEPLOYMENTS, "changes-shop"))), eq(BuildTrigger.IMPORT), eq(NOW), isNull(),
                eq(false), eq(notifiedAt));
        assertThat(metrics.triggered).containsExactly("deployments:IMPORT:3");
    }

    /** A system or project the indexes do not list yet has no part; the shell is asked for all the same. */
    @Test
    void requestBecauseTheDeploymentLogWasImported_whenTheScopeNamesWhatTheIndexesDoNotList_thenTheShellAlone() {
        DocumentationBuildTrigger withDeployments = triggerFor(propertiesOf(Map.of(DEPLOYMENTS,
                deploymentsSite())), deploymentLog());
        everyPartPublished();

        withDeployments.requestBecauseTheDeploymentLogWasImported(scope("catalog", Set.of("CAT")));

        verify(requests).requestAll(eq(List.of(PartKey.shellOf(DEPLOYMENTS))), eq(BuildTrigger.IMPORT), eq(NOW),
                isNull(), eq(false));
    }

    /**
     * <b>The first publication in parts</b>, after a whole-site one: only the shell has been published, the old
     * whole site. A webhook call asks for its own parts with the call, and for every other part that was never
     * published without it - only a pending request keeps the new shell from replacing the old one before them.
     */
    @Test
    void requestBecauseTheDeploymentLogWasImported_whenPartsWereNeverPublished_thenTheyAreAskedForAsWell() {
        DocumentationBuildTrigger withDeployments = triggerFor(propertiesOf(Map.of(DEPLOYMENTS,
                deploymentsSite())), deploymentLog());
        when(builds.publishedPartsOf(DEPLOYMENTS)).thenReturn(List.of(published(SitePart.SHELL)));
        Instant notifiedAt = NOW.minusSeconds(40);

        int parts = withDeployments.requestBecauseTheDeploymentLogWasImported(scope("ORDERS", Set.of("SHOP"))
                .notifiedAt(notifiedAt));

        assertThat(parts).isEqualTo(5);
        verify(requests).requestAll(eq(List.of(PartKey.shellOf(DEPLOYMENTS), PartKey.of(DEPLOYMENTS, "system-orders"),
                        PartKey.of(DEPLOYMENTS, "changes-shop"))), eq(BuildTrigger.IMPORT), eq(NOW), isNull(),
                eq(false), eq(notifiedAt));
        verify(requests).requestAll(eq(List.of(PartKey.of(DEPLOYMENTS, "system-shipping"),
                        PartKey.of(DEPLOYMENTS, "changes-ship"))), eq(BuildTrigger.IMPORT), eq(NOW), isNull(),
                eq(false));
        assertThat(metrics.triggered).containsExactly("deployments:IMPORT:5");
    }

    /** A part of the scope that was never published is asked for once, with the call. */
    @Test
    void requestBecauseTheDeploymentLogWasImported_whenOnlyAPartOfTheScopeWasNeverPublished_thenNothingMore() {
        DocumentationBuildTrigger withDeployments = triggerFor(propertiesOf(Map.of(DEPLOYMENTS,
                deploymentsSite())), deploymentLog());
        when(builds.publishedPartsOf(DEPLOYMENTS)).thenReturn(List.of(published(SitePart.SHELL),
                published("system-shipping"), published("changes-ship"), published("changes-shop")));

        int parts = withDeployments.requestBecauseTheDeploymentLogWasImported(scope("ORDERS", Set.of("SHOP")));

        assertThat(parts).isEqualTo(3);
        verify(requests).requestAll(eq(List.of(PartKey.shellOf(DEPLOYMENTS), PartKey.of(DEPLOYMENTS, "system-orders"),
                        PartKey.of(DEPLOYMENTS, "changes-shop"))), eq(BuildTrigger.IMPORT), eq(NOW), isNull(),
                eq(false));
        verify(requests, times(1)).requestAll(any(), any(), any(), any(), anyBoolean());
    }

    /** Sites do not trigger each other: a model import reaches the deployment site's links with the hourly import. */
    @Test
    void requestBecauseTheArchitectureWasImported_whenADeploymentsSiteExists_thenItIsNotAskedFor() {
        DocumentationBuildTrigger withDeployments = triggerFor(propertiesOf(Map.of(DEPLOYMENTS,
                deploymentsSite())), deploymentLog());

        assertThat(withDeployments.requestBecauseTheArchitectureWasImported("dev")).isZero();
        assertThat(withDeployments.requestBecauseTheGovernanceWasImported()).isZero();
    }

    @Test
    void requestBecauseNothingElsePublishesTheSite_whenADeploymentsSiteExists_thenItIsLeftToTheImport() {
        DocumentationBuildTrigger withDeployments = triggerFor(propertiesOf(Map.of(DEPLOYMENTS,
                deploymentsSite())), deploymentLog());

        assertThat(withDeployments.requestBecauseNothingElsePublishesTheSite()).isZero();
    }

    @Test
    void requestBecauseTheDeploymentLogWasImported_whenNoSiteHasThatContent_thenNothingIsAskedFor() {
        assertThat(trigger.requestBecauseTheDeploymentLogWasImported(scope("orders", Set.of("SHOP")))).isZero();
        assertThat(trigger.requestBecauseTheDeploymentLogWasReconciled()).isZero();

        verify(requests, never()).requestAll(any(), any(), any(), any(), anyBoolean());
        verify(requests, never()).requestAll(any(), any(), any(), any(), anyBoolean(), any());
    }

    /** Every part of the deployments site has been published: what the site looks like after its first pass. */
    private void everyPartPublished() {
        when(builds.publishedPartsOf(DEPLOYMENTS)).thenReturn(List.of(published(SitePart.SHELL),
                published("system-orders"), published("system-shipping"), published("changes-ship"),
                published("changes-shop")));
    }

    private static PublishedPart published(String part) {
        return new PublishedPart(part, DEPLOYMENTS + "/" + part + "/1/", NOW.minusSeconds(3600), "digest", 40);
    }

    private static SiteProperties.Site deploymentsSite() {
        SiteProperties.Site site = new SiteProperties.Site();
        site.setPerEnvironment(false);
        site.setContent("deployment-log");
        return site;
    }

    /** What a webhook call names: a deployment of the system, and the Jira projects of its changelog. */
    private static DeploymentLogImportScope scope(String system, Set<String> projects) {
        return DeploymentLogImportScope.of(new DeploymentLogImportScope.DeploymentNotice("orders-api-PROD-1", null,
                LocalDate.of(2026, 8, 27)), system, true, projects);
    }

    /**
     * The deployment-log content source over what the import stored: the systems orders and shipping, and the
     * Jira projects SHIP and SHOP.
     */
    private static DeploymentLogContent deploymentLog() {
        DeploymentLogResourceRepository resources = mock(DeploymentLogResourceRepository.class,
                withSettings().strictness(Strictness.LENIENT));
        DeploymentLogResourceContent content = mock(DeploymentLogResourceContent.class,
                withSettings().strictness(Strictness.LENIENT));
        byte[] index = new byte[0];
        when(resources.find(any(), isNull())).thenAnswer(invocation -> Optional.of(new DeploymentLogResource(
                invocation.getArgument(0), null, "\"index\"", index, 0, NOW)));
        when(content.systems(index)).thenReturn(Optional.of(new DeploymentLogSystems(List.of(
                new DeploymentLogSystems.SystemEntry("orders", null, List.of(), List.of()),
                new DeploymentLogSystems.SystemEntry("Shipping", null, List.of(), List.of())))));
        when(content.jiraProjects(index)).thenReturn(Optional.of(List.of("SHOP", "SHIP")));
        byte[] issues = new byte[]{1};
        when(resources.find(eq(DeploymentLogResourceKind.JIRA_ISSUES), notNull())).thenAnswer(invocation ->
                Optional.of(new DeploymentLogResource(DeploymentLogResourceKind.JIRA_ISSUES,
                        invocation.getArgument(1), "\"issues\"", issues, 1, NOW)));
        // Every project has an issue deployed now, so that it is active and has a part.
        when(content.jiraIssues(issues)).thenReturn(Optional.of(new DeploymentLogJiraIssues("any", List.of(
                new DeploymentLogJiraIssues.Issue("ANY-1", null, null, null,
                        new DeploymentLogJiraIssues.LatestDeployment("d-1", NOW), List.of())))));
        DeploymentLogUpstream upstream = mock(DeploymentLogUpstream.class);
        when(upstream.isConfigured()).thenReturn(true);
        when(resources.findRefs(DeploymentLogResourceKind.JIRA_ISSUES)).thenAnswer(invocation -> List.of("SHOP", "SHIP").stream()
                .map(key -> new DeploymentLogResourceRef(DeploymentLogResourceKind.JIRA_ISSUES, key, "\"issues\""))
                .toList());
        return new DeploymentLogContent(upstream, resources, content, new DeploymentLogActiveProjects(resources,
                content, new DeploymentLogPresentationProperties(), Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    /** A site of the content source {@code FakeGovernanceContent} resolves to, without environments. */
    private static SiteProperties.Site governanceSite() {
        SiteProperties.Site site = new SiteProperties.Site();
        site.setPerEnvironment(false);
        site.setContent("governance");
        return site;
    }

    private DocumentationBuildTrigger triggerFor(SiteProperties properties, ContentSource extra) {
        DocumentationSites configured = new DocumentationSites(properties);
        ContentSources sources = new ContentSources(List.of(
                new SystemDocumentationContent(new NoArchitectureModel(), new NoCustomDocumentation()),
                new StaticSiteContent(), extra), configured);
        return new DocumentationBuildTrigger(requests, configured, new ContentSourcePartition(sources),
                new NoArchitectureModel(), sources, metrics, builds, pickup, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /**
     * A stand-in for the governance content source: this test is about the trigger, not about the governance
     * site's own pages, so it only needs {@code id()} and {@code publishedByTheGovernanceImport()}. Its
     * partition is inherited from {@link StaticSiteContent}, which is shell-only the same way the governance
     * site is.
     */
    private static final class FakeGovernanceContent extends StaticSiteContent {

        @Override
        public String id() {
            return "governance";
        }

        @Override
        public boolean publishedByTheGovernanceImport() {
            return true;
        }

        @Override
        public boolean takesSiteUploads() {
            return false;
        }
    }

    private DocumentationBuildTrigger triggerFor(SiteProperties properties) {
        return triggerFor(properties, new NoArchitectureModel());
    }

    private DocumentationBuildTrigger triggerFor(SiteProperties properties,
                                                 ch.admin.bit.jeap.doc.domain.port.ArchitectureModelSource model) {
        DocumentationSites configured = new DocumentationSites(properties);
        ContentSources sources = new ContentSources(List.of(
                new SystemDocumentationContent(model, new NoCustomDocumentation()), new StaticSiteContent()),
                configured);
        return new DocumentationBuildTrigger(requests, configured, new ContentSourcePartition(sources), model,
                sources, metrics, builds, pickup, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /**
     * A landscape of the given systems, in every environment. What the import asks for is every part of the
     * site, and a site has one part per system - so the parts only exist where a model says the systems do.
     */
    private static ch.admin.bit.jeap.doc.domain.port.ArchitectureModelSource landscapeOf(String... slugs) {
        return new NoArchitectureModel() {
            @Override
            public boolean isConfiguredFor(String environment) {
                return true;
            }

            @Override
            public List<String> systemSlugsOf(String environment) {
                return List.of(slugs);
            }
        };
    }

    private static SiteProperties propertiesOf(Map<String, SiteProperties.Site> sites) {
        SiteProperties properties = new SiteProperties();
        properties.setSites(new LinkedHashMap<>(sites));
        return properties;
    }
}
