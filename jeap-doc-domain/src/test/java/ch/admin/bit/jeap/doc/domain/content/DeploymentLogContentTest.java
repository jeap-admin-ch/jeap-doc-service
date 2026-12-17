package ch.admin.bit.jeap.doc.domain.content;

import ch.admin.bit.jeap.doc.domain.ContentSourcePartition;
import ch.admin.bit.jeap.doc.domain.DeploymentLogPresentationProperties;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.NoCustomDocumentation;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureSnapshot;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelSource;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogActiveProjects;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportScope;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssues;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceRef;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSystems;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModelFixture.system;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The deployment-log content source: one tree in parts, published by the deployment-log import, and refused where
 * no Deployment Log Service is configured for it.
 */
class DeploymentLogContentTest {

    /** When the issue of every project was deployed, and the time the parts are asked for. */
    private static final Instant ACTIVE_AT = Instant.parse("2026-12-10T10:00:00Z");

    @Test
    void id_thenDeploymentLog() {
        assertThat(content(true).id()).isEqualTo("deployment-log");
    }

    @Test
    void publishedByTheDeploymentLogImport_thenTrueAndByNothingElse() {
        DeploymentLogContent content = content(true);

        assertThat(content.publishedByTheDeploymentLogImport()).isTrue();
        assertThat(content.publishedByTheGovernanceImport()).isFalse();
        assertThat(content.takesSiteUploads()).isFalse();
    }

    @Test
    void check_whenNoDeploymentLogServiceIsConfigured_thenStartupIsRefused() {
        assertThatThrownBy(() -> content(false).check(site(List.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("deployments")
                .hasMessageContaining("no Deployment Log Service is configured");
    }

    @Test
    void check_whenTheSiteHasEnvironments_thenStartupIsRefused() {
        SiteEnvironment prod = new SiteEnvironment("prod", "PROD", "Production", 1, true, true);

        assertThatThrownBy(() -> content(true).check(site(List.of(prod))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("per-environment: false");
    }

    @Test
    void check_whenADeploymentLogServiceIsConfigured_thenTheStartupIsNotRefused() {
        content(true).check(site(List.of()));
    }

    /**
     * The parts come from the deployment log, whatever the architecture repositories know: the deployment site
     * documents the deployment log's systems and Jira projects, not the architecture model's.
     */
    @Test
    void partition_whenArchitectureModelsAreImported_thenThePartsAreTheDeploymentLogsSystemsAndProjects() {
        ArchitectureModelSource models = mock(ArchitectureModelSource.class);
        when(models.isConfiguredFor(any())).thenReturn(true);
        when(models.read(any())).thenReturn(new ArchitectureSnapshot(ArchitectureModel.of(List.of(
                system("orders"), system("shipping"))), Instant.EPOCH));
        SiteProperties properties = new SiteProperties();
        SiteProperties.Site deployments = new SiteProperties.Site();
        deployments.setTitle("Deployments");
        deployments.setPerEnvironment(false);
        deployments.setContent(DeploymentLogContent.SOURCE_ID);
        properties.setSites(new LinkedHashMap<>(Map.of("deployments", deployments)));
        DocumentationSites sites = new DocumentationSites(properties);
        ContentSourcePartition partition = new ContentSourcePartition(new ContentSources(List.of(
                new SystemDocumentationContent(models, new NoCustomDocumentation()),
                content(true, List.of("billing"), List.of("BILL"))), sites));

        assertThat(partition.partsOf(sites.find("deployments").orElseThrow())).extracting(SitePart::id)
                .containsExactly("shell", "system-billing", "changes-bill");
    }

    /**
     * A scoped import changed the shell, the parts of its systems, whether their versions flowed or their current
     * state changed, and the parts of its Jira projects; a name the indexes do not list has no part.
     */
    @Test
    void partsChangedBy_aScopedImport_thenTheShellAndThePartsOfItsSystemsAndProjects() {
        DeploymentLogContent content = content(true, List.of("billing", "Orders", "shipping"),
                List.of("BILL", "SHOP"));
        DeploymentLogImportScope scope = DeploymentLogImportScope.of(new DeploymentLogImportScope.DeploymentNotice(
                        "orders-api-1", null, LocalDate.of(2026, 8, 27)), "ORDERS", false, Set.of("SHOP", "CAT"))
                .merge(DeploymentLogImportScope.of(new DeploymentLogImportScope.DeploymentNotice(
                        "shipping-api-1", null, LocalDate.of(2026, 8, 27)), "shipping", true, Set.of()));

        assertThat(content.partsChangedBy(site(List.of()), scope)).extracting(SitePart::id)
                .containsExactly("shell", "system-orders", "system-shipping", "changes-shop");
    }

    private static DeploymentLogContent content(boolean configured) {
        return content(configured, List.of(), List.of());
    }

    /** Over what the import stored: a systems index and a Jira projects index. */
    private static DeploymentLogContent content(boolean configured, List<String> systems, List<String> projects) {
        DeploymentLogUpstream upstream = mock(DeploymentLogUpstream.class);
        when(upstream.isConfigured()).thenReturn(configured);
        DeploymentLogResourceRepository resources = mock(DeploymentLogResourceRepository.class);
        DeploymentLogResourceContent content = mock(DeploymentLogResourceContent.class);
        byte[] systemsIndex = "systems".getBytes(StandardCharsets.UTF_8);
        byte[] projectsIndex = "projects".getBytes(StandardCharsets.UTF_8);
        when(resources.find(DeploymentLogResourceKind.SYSTEMS_INDEX, null)).thenReturn(Optional.of(
                new DeploymentLogResource(DeploymentLogResourceKind.SYSTEMS_INDEX, null, "\"s\"", systemsIndex,
                        systemsIndex.length, Instant.EPOCH)));
        when(resources.find(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, null)).thenReturn(Optional.of(
                new DeploymentLogResource(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, null, "\"p\"",
                        projectsIndex, projectsIndex.length, Instant.EPOCH)));
        when(content.systems(systemsIndex)).thenReturn(Optional.of(new DeploymentLogSystems(systems.stream()
                .map(name -> new DeploymentLogSystems.SystemEntry(name, null, List.of(), List.of())).toList())));
        when(content.jiraProjects(projectsIndex)).thenReturn(Optional.of(projects));
        // Every project has an issue deployed now, so that it is active and has a part.
        byte[] issues = "issues".getBytes(StandardCharsets.UTF_8);
        lenient().when(resources.find(eq(DeploymentLogResourceKind.JIRA_ISSUES), notNull())).thenAnswer(invocation ->
                Optional.of(new DeploymentLogResource(DeploymentLogResourceKind.JIRA_ISSUES, invocation.getArgument(1),
                        "\"i\"", issues, issues.length, Instant.EPOCH)));
        lenient().when(content.jiraIssues(issues)).thenReturn(Optional.of(new DeploymentLogJiraIssues("any", List.of(
                new DeploymentLogJiraIssues.Issue("ANY-1", null, null, null,
                        new DeploymentLogJiraIssues.LatestDeployment("d-1", ACTIVE_AT), List.of())))));
        lenient().when(resources.findRefs(DeploymentLogResourceKind.JIRA_ISSUES)).thenAnswer(invocation -> projects.stream()
                .map(key -> new DeploymentLogResourceRef(DeploymentLogResourceKind.JIRA_ISSUES, key, "\"issues\""))
                .toList());
        return new DeploymentLogContent(upstream, resources, content, new DeploymentLogActiveProjects(resources,
                content, new DeploymentLogPresentationProperties(), Clock.fixed(ACTIVE_AT, ZoneOffset.UTC)));
    }

    private static Site site(List<SiteEnvironment> environments) {
        return new Site("deployments", "Deployments", null, null, null, null, environments, false, false, 1, null,
                DeploymentLogContent.SOURCE_ID);
    }
}
