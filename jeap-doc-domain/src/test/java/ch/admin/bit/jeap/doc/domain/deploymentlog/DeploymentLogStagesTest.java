package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.NoArchitectureModel;
import ch.admin.bit.jeap.doc.domain.NoCustomDocumentation;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.content.StaticSiteContent;
import ch.admin.bit.jeap.doc.domain.content.SystemDocumentationContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.Listing;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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
 * What a stage page reads live: whether anything is answered, and where its rows link to. Which deployments a
 * stage lists is {@code DeploymentLogPagesTest}'s business.
 */
class DeploymentLogStagesTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final DeploymentLogEntry ORDERS = new DeploymentLogEntry("orders-api-PROD-41", false, "SUCCESS",
            Instant.parse("2026-12-10T09:00:00Z"), Instant.parse("2026-12-10T09:03:05Z"), "pipeline", "orders",
            "orders-api", "PROD", List.of("CODE"), "2.4.0", List.of());
    private static final DeploymentLogEntry UNLISTED = new DeploymentLogEntry("catalog-PROD-7", false, "FAILURE",
            Instant.parse("2026-12-10T08:00:00Z"), null, null, "catalog", "catalog-web", "PROD", List.of(), "1.0.0",
            List.of());

    private final DeploymentLogPages pages = mock(DeploymentLogPages.class);
    private final InMemoryLinkLookups lookups = new InMemoryLinkLookups();

    @BeforeEach
    void setUp() {
        when(pages.stage(any(), any())).thenReturn(Optional.empty());
        when(pages.stage("prod", NOW)).thenReturn(Optional.of(new DeploymentLogPages.StageList("PROD",
                new Listing<>(List.of(ORDERS, UNLISTED), 12))));
    }

    /**
     * Each row links to the pages the newest publication of the site has: the system and the component of a
     * deployment that has them, and nothing for one the site has no page of.
     */
    @Test
    void of_thenTheListingWithThePagesOfTheSiteEachRowLinksTo() {
        lookups.store(PartKey.of("deployments", "system-orders"), 1, new DeploymentLogLinkLookup(NOW,
                Map.of("orders", "systems/orders/"),
                Map.of("orders", Map.of("orders-api", "systems/orders/components/orders-api/")),
                Map.of()));

        DeploymentLogStages.Stage stage = stagesWith(site(DeploymentsContent.ID)).of("prod").orElseThrow();

        assertThat(stage.environment()).describedAs("as the Deployment Log Service lists it").isEqualTo("PROD");
        assertThat(stage.total()).isEqualTo(12);
        assertThat(stage.deployments()).containsExactly(
                new DeploymentLogStages.Row(ORDERS, new DeploymentLogLinks("systems/orders/",
                        "systems/orders/components/orders-api/", Map.of())),
                new DeploymentLogStages.Row(UNLISTED, new DeploymentLogLinks(null, null, Map.of())));
    }

    /** Before the site is first published, or where the links cannot be read, the rows come without them. */
    @Test
    void of_whenTheLinksCannotBeRead_thenTheRowsWithoutThem() {
        lookups.failWith(new IllegalStateException("database timeout"));

        DeploymentLogStages.Stage stage = stagesWith(site(DeploymentsContent.ID)).of("prod").orElseThrow();

        assertThat(stage.deployments()).extracting(DeploymentLogStages.Row::links)
                .containsOnly(DeploymentLogLinks.NONE);
    }

    @Test
    void of_whenTheEnvironmentIsNotListed_thenNothing() {
        assertThat(stagesWith(site(DeploymentsContent.ID)).of("QA")).isEmpty();
    }

    /** What is read here is open, and must not show what no open site shows. */
    @Test
    void of_whenNoSiteShowsTheDeploymentLog_thenNothingIsRead() {
        assertThat(stagesWith(site(StaticSiteContent.SOURCE_ID)).of("prod")).isEmpty();
        verify(pages, never()).stage(any(), any());
    }

    private DeploymentLogStages stagesWith(SiteProperties.Site site) {
        SiteProperties properties = new SiteProperties();
        properties.setSites(new LinkedHashMap<>(Map.of("deployments", site)));
        DocumentationSites configured = new DocumentationSites(properties);
        ContentSources sources = new ContentSources(List.of(
                new SystemDocumentationContent(new NoArchitectureModel(), new NoCustomDocumentation()),
                new StaticSiteContent(), new DeploymentsContent()), configured);
        return new DeploymentLogStages(pages, new DeploymentLogLinkLookups(lookups), configured, sources,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static SiteProperties.Site site(String content) {
        SiteProperties.Site site = new SiteProperties.Site();
        site.setTitle("Site");
        site.setPerEnvironment(false);
        site.setContent(content);
        return site;
    }

    /** A content source the deployment-log import publishes; its partition does not matter here. */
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
