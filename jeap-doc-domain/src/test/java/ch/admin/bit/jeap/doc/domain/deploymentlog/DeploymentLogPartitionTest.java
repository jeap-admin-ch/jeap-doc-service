package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DeploymentLogPresentationProperties;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * The parts of the deployment site: the shell, a part per system and a part per Jira project, named and slugged
 * as the site plan names the pages they own.
 */
class DeploymentLogPartitionTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneId.of("Europe/Zurich"));
    private static final Site SITE = new Site("deployments", "Deployments", null, null, null, null, List.of(),
            false, false, 1, null, "deployment-log");

    private final StoredDeploymentLog stored = new StoredDeploymentLog()
            .systems(new DeploymentLogSystems(List.of(system("Shipping"), system("orders"))))
            .activeJiraProjects(NOW.minusSeconds(3600), "SHIP", "ORD");
    private final DeploymentLogPartition partition = partitionOver(stored);

    @Test
    void partsOf_thenTheShellFirstThenEverySystemThenEveryProject() {
        assertThat(partition.partsOf(SITE)).extracting(SitePart::id, SitePart::tree, SitePart::routePrefixes)
                .containsExactly(
                        tuple("shell", "", List.of()),
                        tuple("system-orders", "systems/orders", List.of("/systems/orders/")),
                        tuple("system-shipping", "systems/shipping", List.of("/systems/shipping/")),
                        tuple("changes-ord", "changes/ord", List.of("/changes/ord/")),
                        tuple("changes-ship", "changes/ship", List.of("/changes/ship/")));
    }

    /**
     * The shell writes the site's own pages and owns no subtree; a system's or a project's part owns its subtree
     * and nothing else, so a request resolves to exactly one part.
     */
    @Test
    void partsOf_thenTheShellCarriesTheWholeTreeAndEveryOtherPartOneSubtree() {
        List<SitePart> parts = partition.partsOf(SITE);

        SitePart shell = parts.getFirst();
        assertThat(shell.isShell()).isTrue();
        assertThat(shell.carriesWholeEnvironments()).isTrue();
        assertThat(shell.carriesSystems()).describedAs("the systems are parts of their own").isFalse();
        SitePart orders = partition.partOf(SITE, "system-orders").orElseThrow();
        assertThat(orders.carriesWholeEnvironments()).isFalse();
        assertThat(orders.owns("/systems/orders/components/orders-api/")).isTrue();
        assertThat(orders.owns("/systems/orders-intake/")).describedAs("not half a segment").isFalse();
        assertThat(orders.owns("/systems/")).isFalse();
        assertThat(partition.partOf(SITE, "changes-ship").orElseThrow().owns("/changes/ship/ship-7/")).isTrue();
    }

    /** Serving a path asks for a part by its id, and that must not read anything. */
    @Test
    void partOf_thenItAnswersFromTheIdAloneWithoutARead() {
        DeploymentLogResourceRepository resources = mock(DeploymentLogResourceRepository.class);
        DeploymentLogResourceContent content = mock(DeploymentLogResourceContent.class);
        DeploymentLogPartition reading = new DeploymentLogPartition(resources, content,
                new DeploymentLogActiveProjects(resources, content, new DeploymentLogPresentationProperties(), CLOCK));

        assertThat(reading.partOf(SITE, "shell")).contains(reading.shellOf(SITE));
        assertThat(reading.partOf(SITE, "system-billing")).hasValueSatisfying(part -> {
            assertThat(part.key()).isEqualTo(PartKey.of("deployments", "system-billing"));
            assertThat(part.routePrefixes()).containsExactly("/systems/billing/");
        });
        assertThat(reading.partOf(SITE, "changes-bill")).hasValueSatisfying(part ->
                assertThat(part.routePrefixes()).containsExactly("/changes/bill/"));
        verifyNoInteractions(resources, content);
    }

    @Test
    void partOf_whenTheIdIsNoneThisPartitionProduces_thenEmpty() {
        assertThat(partition.partOf(SITE, "system-")).isEmpty();
        assertThat(partition.partOf(SITE, "changes-")).isEmpty();
        assertThat(partition.partOf(SITE, "system-../shell")).isEmpty();
        assertThat(partition.partOf(SITE, "system-Orders")).isEmpty();
        assertThat(partition.partOf(SITE, "environment-dev")).isEmpty();
        assertThat(partition.partOf(SITE, null)).isEmpty();
    }

    /** The parts are named by the slugs the plan gives the pages, so every page the plan has is in a part. */
    @Test
    void partsOf_thenTheSlugsAreThePlans() {
        stored.systems(new DeploymentLogSystems(List.of(system("Orders"), system("orders "), system("Ord-ers"),
                        system("Ord ers"), system("!!"))))
                .activeJiraProjects(NOW.minusSeconds(3600), "SHIP", "ship");

        DeploymentLogSitePlan plan = new DeploymentLogPages(stored, stored.deployments, stored,
                new DeploymentLogPresentationProperties(), CLOCK, activeOver(stored)).plan(NOW);

        assertThat(partition.partsOf(SITE)).isEqualTo(partition.partsOf(SITE, plan));
        assertThat(partition.partsOf(SITE)).extracting(SitePart::id)
                .containsExactly("shell", "system-x", "system-ord-ers", "system-ord-ers-2", "system-orders",
                        "changes-ship");
    }

    /** Two names with one slug: the second gets a numbered one, as its pages do, and its part is named after it. */
    @Test
    void partsNaming_whenTwoSystemsShareASlug_thenEachIsNamedByItsOwn() {
        stored.systems(new DeploymentLogSystems(List.of(system("Ord ers"), system("Ord-ers"))));

        assertThat(partition.partsNaming(SITE, List.of("ORD-ERS"), List.of())).extracting(SitePart::id)
                .containsExactly("system-ord-ers-2");
        assertThat(partition.partsDocumenting(SITE, null, "ord ers")).extracting(SitePart::id)
                .containsExactly("system-ord-ers");
    }

    /** A webhook call names a system and Jira projects as they are spelt upstream; an unknown name has no part. */
    @Test
    void partsNaming_thenTheKnownSystemsAndProjectsIgnoringCase() {
        assertThat(partition.partsNaming(SITE, Set.of("SHIPPING", "catalog"), Set.of("ord", "NONE")))
                .extracting(SitePart::id)
                .containsExactly("system-shipping", "changes-ord");
    }

    /** Nothing imported yet: the site is its shell. */
    @Test
    void partsOf_whenNothingWasImported_thenTheShellAlone() {
        StoredDeploymentLog empty = new StoredDeploymentLog();

        assertThat(partitionOver(empty).partsOf(SITE)).extracting(SitePart::id)
                .containsExactly("shell");
    }

    /**
     * The index lists every project a changelog ever named, misspelt keys of old commit messages too. Only a
     * project with an issue deployed within the activity period has a part, as only then the plan has its pages.
     */
    @Test
    void partsOf_whenAProjectHadNoDeploymentWithinTheActivityPeriod_thenItHasNoPart() {
        Instant longAgo = NOW.minus(java.time.Duration.ofDays(31));
        stored.jiraProjects("SHIP", "ORD", "SHPI")
                .jiraIssues(issuesOf("ORD", longAgo))
                .jiraIssues(issuesOf("SHPI", longAgo));

        assertThat(partition.partsOf(SITE)).extracting(SitePart::id)
                .containsExactly("shell", "system-orders", "system-shipping", "changes-ship");
        assertThat(partition.partsNaming(SITE, List.of(), List.of("ORD", "SHIP"))).extracting(SitePart::id)
                .containsExactly("changes-ship");
        DeploymentLogSitePlan plan = new DeploymentLogPages(stored, stored.deployments, stored,
                new DeploymentLogPresentationProperties(), CLOCK, activeOver(stored)).plan(NOW);
        assertThat(plan.projects()).extracting(DeploymentLogSitePlan.PlannedProject::key).containsExactly("SHIP");
        assertThat(partition.partsOf(SITE)).isEqualTo(partition.partsOf(SITE, plan));
    }

    /** A project whose issues were never deployed, as far as the Deployment Log Service knows, is not active. */
    @Test
    void partsOf_whenAProjectHasNoIssueWithADeployment_thenItHasNoPart() {
        stored.jiraProjects("SHIP", "ORD")
                .jiraIssues(new DeploymentLogJiraIssues("ORD", List.of(new DeploymentLogJiraIssues.Issue("ORD-1",
                        null, null, null, null, List.of()))));

        assertThat(partition.partsOf(SITE)).extracting(SitePart::id).contains("changes-ship")
                .doesNotContain("changes-ord");
    }

    private static DeploymentLogPartition partitionOver(StoredDeploymentLog log) {
        return new DeploymentLogPartition(log, log, activeOver(log));
    }

    private static DeploymentLogActiveProjects activeOver(StoredDeploymentLog log) {
        return new DeploymentLogActiveProjects(log, log, new DeploymentLogPresentationProperties(), CLOCK);
    }

    private static DeploymentLogJiraIssues issuesOf(String project, Instant deployedAt) {
        return new DeploymentLogJiraIssues(project, List.of(new DeploymentLogJiraIssues.Issue(project + "-1", null,
                null, null, new DeploymentLogJiraIssues.LatestDeployment(project + "-deployment", deployedAt),
                List.of())));
    }

    private static DeploymentLogSystems.SystemEntry system(String name) {
        return new DeploymentLogSystems.SystemEntry(name, null, List.of(), List.of());
    }
}
