package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DeploymentLogImportProperties;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.content.ContentSource;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.content.StaticSiteContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeploymentLogImportSchedulingTest {

    @Test
    void whenASiteUsesARegisteredDeploymentSource_thenTheUpstreamIsRequiredAtStartup() {
        context("deployment-history", false).run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(ctx.getStartupFailure()).rootCause().hasMessageContaining("'reports'")
                    .hasMessageContaining("'deployment-history'").hasMessageContaining("jeap.doc.deploymentlog.url");
        });
        context("deployment-history", true).run(ctx -> assertThat(ctx).hasNotFailed());
    }

    @Test
    void whenTheRegisteredDeploymentSourceIsUnused_thenTheUpstreamIsOptional() {
        context(StaticSiteContent.SOURCE_ID, false).run(ctx -> assertThat(ctx).hasNotFailed());
    }

    private static ApplicationContextRunner context(String content, boolean configured) {
        SiteProperties.Site site = new SiteProperties.Site();
        site.setPerEnvironment(false);
        site.setContent(content);
        SiteProperties properties = new SiteProperties();
        properties.setSites(Map.of("reports", site));

        ContentSource deploymentSource = mock(ContentSource.class);
        when(deploymentSource.id()).thenReturn("deployment-history");
        when(deploymentSource.publishedByTheDeploymentLogImport()).thenReturn(true);
        DeploymentLogUpstream upstream = mock(DeploymentLogUpstream.class);
        when(upstream.isConfigured()).thenReturn(configured);
        return new ApplicationContextRunner()
                .withUserConfiguration(DeploymentLogImportScheduling.class)
                .withBean(DeploymentLogImportProperties.class)
                .withBean(DeploymentLogImportPickup.class, () -> mock(DeploymentLogImportPickup.class))
                .withBean(DeploymentLogUpstream.class, () -> upstream)
                .withBean(DocumentationSites.class, () -> new DocumentationSites(properties))
                .withBean(ContentSource.class, () -> deploymentSource)
                .withBean(StaticSiteContent.class)
                .withBean(ContentSources.class);
    }
}
