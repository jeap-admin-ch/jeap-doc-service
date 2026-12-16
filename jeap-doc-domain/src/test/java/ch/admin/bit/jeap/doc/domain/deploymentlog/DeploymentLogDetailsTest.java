package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.NoArchitectureModel;
import ch.admin.bit.jeap.doc.domain.NoCustomDocumentation;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.content.StaticSiteContent;
import ch.admin.bit.jeap.doc.domain.content.SystemDocumentationContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * One stored deployment, answered only where a site shows the deployment log - what is read here is open.
 */
class DeploymentLogDetailsTest {

    private static final DeploymentLogDeployment DEPLOYMENT = new DeploymentLogDeployment("orders-api-PROD-41",
            LocalDate.of(2026, 10, 20), "sha256:9b1f", "orders", "orders-api", "PROD",
            Instant.parse("2026-10-20T14:12:00Z"), """
                    {"buildUrl":"https://build.example/run/41","addedLater":{"operator":"pipeline"}}
                    """.getBytes(StandardCharsets.UTF_8));

    private final DeploymentLogDeploymentRepository deployments = mock(DeploymentLogDeploymentRepository.class);
    private final InMemoryLinkLookups lookups = new InMemoryLinkLookups();
    private final DeploymentLogResourceContent content = mock(DeploymentLogResourceContent.class);

    /** What the adapter reads of the payload, which is the only part answered. */
    private static final DeploymentLogDetails.Deployment PUBLISHED = new DeploymentLogDetails.Deployment(
            "orders-api-PROD-41", "DEPLOYMENT", "SUCCESS", null, Instant.parse("2026-10-20T14:12:00Z"),
            Instant.parse("2026-10-20T14:15:00Z"), "deploy-bot", "orders", "orders-api", "PROD", "NEW",
            List.of("CODE"), null, null, null, null, null, Map.of(), null);

    private static final DeploymentLogDetails.Deployment WITH_CHANGELOG = new DeploymentLogDetails.Deployment(
            "orders-api-PROD-41", "DEPLOYMENT", "SUCCESS", null, Instant.parse("2026-10-20T14:12:00Z"), null, null,
            "Orders", "Orders-API", "PROD", null, List.of(), null, null, null, null, null, Map.of(),
            new DeploymentLogDetails.Changelog(null, null, List.of(new DeploymentLogJiraIssueLink("ORD-7", null),
                    new DeploymentLogJiraIssueLink("ORD-8", null))));

    @Test
    void of_whenASiteShowsTheDeploymentLog_thenWhatTheAdapterReadIsAnswered() {
        when(deployments.find("orders-api-PROD-41")).thenReturn(Optional.of(DEPLOYMENT));
        when(content.details(DEPLOYMENT.content())).thenReturn(Optional.of(PUBLISHED));

        assertThat(detailsWith(Map.of("deployments", site(DeploymentsContent.ID))).of("orders-api-PROD-41"))
                .contains(PUBLISHED);
    }

    /** A payload that cannot be read is a defect the adapter logs; the deployment is still found. */
    @Test
    void of_whenThePayloadCannotBeRead_thenTheStoredKeyColumns() {
        when(deployments.find("orders-api-PROD-41")).thenReturn(Optional.of(DEPLOYMENT));
        when(content.details(any())).thenReturn(Optional.empty());

        assertThat(detailsWith(Map.of("deployments", site(DeploymentsContent.ID))).of("orders-api-PROD-41"))
                .contains(new DeploymentLogDetails.Deployment("orders-api-PROD-41", null, null, null,
                        Instant.parse("2026-10-20T14:12:00Z"), null, null, "orders", "orders-api", "PROD", null,
                        List.of(), null, null, null, List.of(), List.of(), Map.of(), null));
    }

    @Test
    void deployment_thenPropertiesAreSortedByKey() {
        DeploymentLogDetails.Deployment deployment = new DeploymentLogDetails.Deployment("d", null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null,
                Map.of("zone", "b", "build", "a", "region", "c"), null);

        assertThat(deployment.properties().keySet()).containsExactly("build", "region", "zone");
    }

    @Test
    void of_whenNothingIsStoredUnderTheIdentifier_thenNothing() {
        when(deployments.find(any())).thenReturn(Optional.empty());

        assertThat(detailsWith(Map.of("deployments", site(DeploymentsContent.ID))).of("orders-api-PROD-42"))
                .isEmpty();
    }

    /** What is stored is not shown on any open site then, so it is not answered either. */
    @Test
    void of_whenNoSiteShowsTheDeploymentLog_thenNothingIsAnsweredAndNothingRead() {
        when(deployments.find(any())).thenReturn(Optional.of(DEPLOYMENT));

        assertThat(detailsWith(Map.of("static", site(StaticSiteContent.SOURCE_ID))).of("orders-api-PROD-41"))
                .isEmpty();
        verify(deployments, never()).find(any());
    }

    @Test
    void of_withoutAnIdentifier_thenNothing() {
        DeploymentLogDetails details = detailsWith(Map.of("deployments", site(DeploymentsContent.ID)));

        assertThat(details.of(null)).isEmpty();
        assertThat(details.of(" ")).isEmpty();
        verify(deployments, never()).find(any());
    }

    /**
     * The links lead to the pages of the newest publication of the site, and are found by the published fields:
     * the system, the component and the issues of the changelog.
     */
    @Test
    void shown_thenThePublishedDetailsAndThePagesOfTheSiteItLinksTo() {
        when(deployments.find("orders-api-PROD-41")).thenReturn(Optional.of(DEPLOYMENT));
        when(content.details(DEPLOYMENT.content())).thenReturn(Optional.of(WITH_CHANGELOG));
        lookups.store(PartKey.of("deployments", "system-orders"),
                new DeploymentLogLinkLookup(Instant.parse("2026-10-20T15:00:00Z"),
                Map.of("orders", "systems/orders/"),
                Map.of("orders", Map.of("orders-api", "systems/orders/components/orders-api/")),
                Map.of("ord-7", "changes/ord/ord-7/")));

        assertThat(detailsWith(Map.of("deployments", site(DeploymentsContent.ID))).shown("orders-api-PROD-41"))
                .contains(new DeploymentLogDetails.Shown(WITH_CHANGELOG, new DeploymentLogLinks("systems/orders/",
                        "systems/orders/components/orders-api/", Map.of("ORD-7", "changes/ord/ord-7/"))));
    }

    /** Before the site is first published, a stored deployment is answered all the same, without links. */
    @Test
    void shown_whenTheSiteWasNotPublishedYet_thenTheDeploymentWithoutLinks() {
        when(deployments.find("orders-api-PROD-41")).thenReturn(Optional.of(DEPLOYMENT));
        when(content.details(DEPLOYMENT.content())).thenReturn(Optional.of(PUBLISHED));

        assertThat(detailsWith(Map.of("deployments", site(DeploymentsContent.ID))).shown("orders-api-PROD-41"))
                .contains(new DeploymentLogDetails.Shown(PUBLISHED, DeploymentLogLinks.NONE));
    }

    /** The links are optional: a failure to read them is logged, and the deployment is still answered. */
    @Test
    void shown_whenTheLinksCannotBeRead_thenTheDeploymentWithoutLinks() {
        when(deployments.find("orders-api-PROD-41")).thenReturn(Optional.of(DEPLOYMENT));
        when(content.details(DEPLOYMENT.content())).thenReturn(Optional.of(PUBLISHED));
        lookups.failWith(new IllegalStateException("database timeout"));

        assertThat(detailsWith(Map.of("deployments", site(DeploymentsContent.ID))).shown("orders-api-PROD-41"))
                .contains(new DeploymentLogDetails.Shown(PUBLISHED, DeploymentLogLinks.NONE));
    }

    @Test
    void shown_whenNoSiteShowsTheDeploymentLog_thenNothingIsReadOrLinked() {
        assertThat(detailsWith(Map.of("static", site(StaticSiteContent.SOURCE_ID))).shown("orders-api-PROD-41"))
                .isEmpty();
        verify(deployments, never()).find(any());
        assertThat(lookups.reads()).isZero();
    }

    private DeploymentLogDetails detailsWith(Map<String, SiteProperties.Site> sites) {
        SiteProperties properties = new SiteProperties();
        properties.setSites(new LinkedHashMap<>(sites));
        DocumentationSites configured = new DocumentationSites(properties);
        ContentSources sources = new ContentSources(List.of(
                new SystemDocumentationContent(new NoArchitectureModel(), new NoCustomDocumentation()),
                new StaticSiteContent(), new DeploymentsContent()), configured);
        return new DeploymentLogDetails(deployments, new DeploymentLogLinkLookups(lookups), content, configured,
                sources);
    }

    private static SiteProperties.Site site(String content) {
        SiteProperties.Site site = new SiteProperties.Site();
        site.setTitle("Site");
        site.setPerEnvironment(false);
        site.setContent(content);
        return site;
    }

    /**
     * A stand-in for a content source the deployment-log import publishes, which this version does not have yet.
     * Its partition is inherited from {@link StaticSiteContent}: this test is about the details, not the site.
     */
    private static final class DeploymentsContent extends StaticSiteContent {

        static final String ID = "deployments";

        @Override
        public String id() {
            return ID;
        }

        @Override
        public boolean publishedByTheDeploymentLogImport() {
            return true;
        }

        @Override
        public boolean takesSiteUploads() {
            return false;
        }
    }
}
