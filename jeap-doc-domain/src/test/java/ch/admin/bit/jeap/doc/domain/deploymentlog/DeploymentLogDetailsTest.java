package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.NoArchitectureModel;
import ch.admin.bit.jeap.doc.domain.NoCustomDocumentation;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.content.StaticSiteContent;
import ch.admin.bit.jeap.doc.domain.content.SystemDocumentationContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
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
    private final DeploymentLogPages pages = mock(DeploymentLogPages.class);

    @Test
    void of_whenASiteShowsTheDeploymentLog_thenOnlyPublicDetailsAreAnswered() {
        when(deployments.find("orders-api-PROD-41")).thenReturn(Optional.of(DEPLOYMENT));

        assertThat(detailsWith(Map.of("deployments", site(DeploymentsContent.ID))).of("orders-api-PROD-41"))
                .contains(new DeploymentLogDetails.Deployment("orders-api-PROD-41", "orders", "orders-api",
                        "PROD", Instant.parse("2026-10-20T14:12:00Z")));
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
     * The links are computed when asked, by the rules the site is written by - not read from a published build -
     * and from the stored deployment, while only its public fields are answered.
     */
    @Test
    void shown_thenThePublicDetailsAndThePagesOfTheSiteItLinksTo() {
        when(deployments.find("orders-api-PROD-41")).thenReturn(Optional.of(DEPLOYMENT));
        DeploymentLogLinks links = new DeploymentLogLinks("/systems/orders/", null, Map.of());
        when(pages.linksOf(DEPLOYMENT)).thenReturn(links);

        assertThat(detailsWith(Map.of("deployments", site(DeploymentsContent.ID))).shown("orders-api-PROD-41"))
                .contains(new DeploymentLogDetails.Shown(new DeploymentLogDetails.Deployment("orders-api-PROD-41",
                        "orders", "orders-api", "PROD", Instant.parse("2026-10-20T14:12:00Z")), links));
    }

    @Test
    void shown_whenNoSiteShowsTheDeploymentLog_thenNothingIsReadOrLinked() {
        assertThat(detailsWith(Map.of("static", site(StaticSiteContent.SOURCE_ID))).shown("orders-api-PROD-41"))
                .isEmpty();
        verify(deployments, never()).find(any());
        verify(pages, never()).linksOf(any());
    }

    private DeploymentLogDetails detailsWith(Map<String, SiteProperties.Site> sites) {
        SiteProperties properties = new SiteProperties();
        properties.setSites(new LinkedHashMap<>(sites));
        DocumentationSites configured = new DocumentationSites(properties);
        ContentSources sources = new ContentSources(List.of(
                new SystemDocumentationContent(new NoArchitectureModel(), new NoCustomDocumentation()),
                new StaticSiteContent(), new DeploymentsContent()), configured);
        return new DeploymentLogDetails(deployments, pages, configured, sources);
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
