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
    private static final Site SITE = new Site("deployments", "Deployments", null, null, null, null, List.of(),
            false, false, 1, null, "deployment-log");

    private final StoredDeploymentLog stored = new StoredDeploymentLog()
            .systems(new DeploymentLogSystems(List.of(system("Shipping"), system("orders"))))
            .jiraProjects("SHIP", "ORD");
    private final DeploymentLogPartition partition = new DeploymentLogPartition(stored, stored);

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
        DeploymentLogPartition reading = new DeploymentLogPartition(resources, content);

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
                .jiraProjects("SHIP", "ship");

        DeploymentLogSitePlan plan = new DeploymentLogPages(stored, stored.deployments, stored,
                new DeploymentLogPresentationProperties(), Clock.fixed(NOW, ZoneId.of("Europe/Zurich"))).plan(NOW);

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

        assertThat(new DeploymentLogPartition(empty, empty).partsOf(SITE)).extracting(SitePart::id)
                .containsExactly("shell");
    }

    private static DeploymentLogSystems.SystemEntry system(String name) {
        return new DeploymentLogSystems.SystemEntry(name, null, List.of(), List.of());
    }
}
