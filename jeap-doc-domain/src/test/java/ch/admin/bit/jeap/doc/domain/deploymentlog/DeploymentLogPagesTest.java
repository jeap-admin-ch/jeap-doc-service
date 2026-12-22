package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DeploymentLogPresentationProperties;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEnvironments.Environment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSitePlan.PlannedSystem;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.ComponentPage;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.IssueRow;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.IssueView;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.Listing;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.ProjectPages;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.Row;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.SystemOverview;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.VersionView;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the deployment site shows: which pages it has, and what each lists within the display limits.
 */
class DeploymentLogPagesTest {

    private static final ZoneId ZURICH = ZoneId.of("Europe/Zurich");
    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    private static final Environment DEV = new Environment("DEV", 1, true, false);
    private static final Environment REF = new Environment("REF", 2, false, false);
    private static final Environment PROD = new Environment("PROD", 3, false, true);

    private final StoredDeploymentLog stored = new StoredDeploymentLog()
            // Given out of staging order: the columns are put in order all the same.
            .environments(new DeploymentLogEnvironments(List.of(PROD, DEV, REF), "DEV", "PROD"))
            .systems(new DeploymentLogSystems(List.of(
                    system("Shipping", "Logistics", "shipping-api", "shipping-ui"),
                    system("orders", null, "orders-api"))));
    private final DeploymentLogPresentationProperties properties = new DeploymentLogPresentationProperties();

    @Test
    void plan_thenEverySystemOfTheIndexHasAPageAndOnlyDeployedComponentsHaveOne() {
        stored.deployments(
                entry("s1", "Shipping", "shipping-api", "REF", daysAgo(1)),
                entry("s2", "shipping", "shipping-api", "PROD", daysAgo(2)),
                // Not in the index, but deployed: it has a page all the same.
                entry("s3", "Shipping", "shipping-worker", "REF", daysAgo(3)),
                // Outside the time window: as if it had never been deployed.
                entry("o1", "orders", "orders-api", "PROD", daysAgo(400)));

        DeploymentLogSitePlan plan = pages().plan(NOW);

        // Midnight in Zurich: a window of whole days does not move by the hour while the data stands still.
        assertThat(plan.since()).isEqualTo(Instant.parse("2025-12-09T23:00:00Z"));
        assertThat(pages().plan(NOW.plus(Duration.ofHours(10))).since()).isEqualTo(plan.since());
        assertThat(plan.systems()).extracting(PlannedSystem::name, PlannedSystem::slug)
                .containsExactly(tuple("orders", "orders"), tuple("Shipping", "shipping"));
        assertThat(plan.componentPath("SHIPPING", "Shipping-API")).contains("/systems/shipping/components/shipping-api/");
        assertThat(plan.componentPath("Shipping", "shipping-worker"))
                .contains("/systems/shipping/components/shipping-worker/");
        assertThat(plan.componentPath("Shipping", "shipping-ui")).describedAs("never deployed").isEmpty();
        assertThat(plan.componentPath("orders", "orders-api")).describedAs("deployed too long ago").isEmpty();
        assertThat(plan.historyPath("shipping", "ref")).contains("/systems/shipping/history/ref/");
        assertThat(plan.system("Shipping").orElseThrow().historyDeployments("REF")).isEqualTo(2);
        assertThat(plan.historyPath("orders", "PROD")).isEmpty();
        assertThat(plan.systemPath("orders")).contains("/systems/orders/");
        assertThat(plan.systemPath("catalog")).describedAs("not in the index").isEmpty();
        assertThat(plan.stagePath("prod")).contains("/stages/prod/");
    }

    /**
     * The issues with a view are the most recently deployed ones within the time window, up to the maximum. One
     * without a view is still listed on its project's view.
     */
    @Test
    void plan_whenThereAreMoreIssuesThanViews_thenTheMostRecentlyDeployedOnesGetOne() {
        properties.getIssues().setMaxPages(2);
        stored.jiraProjects("ORD", "SHIP")
                .jiraIssues(issues("ORD", issue("ORD-9", "PROD", daysAgo(1)), issue("ORD-10", "REF", daysAgo(2)),
                        issue("ORD-11", "REF", daysAgo(500))))
                .jiraIssues(issues("SHIP", issue("SHIP-1", "REF", daysAgo(3))));

        DeploymentLogSitePlan plan = pages().plan(NOW);

        assertThat(plan.projects()).extracting(DeploymentLogSitePlan.PlannedProject::path)
                .containsExactly("/changes/ord/", "/changes/ship/");
        assertThat(plan.issuePath("ord-9")).contains("/changes/ord/ord-9/");
        assertThat(plan.issuePath("ORD-10")).contains("/changes/ord/ord-10/");
        assertThat(plan.issuePath("SHIP-1")).describedAs("beyond the maximum").isEmpty();
        assertThat(plan.issuePath("ORD-11")).describedAs("outside the time window").isEmpty();
    }

    @Test
    void systemOverview_thenARowPerComponentAndAColumnPerEnvironmentInStagingOrder() {
        stored.currentState(new DeploymentLogCurrentState("Shipping", List.of(
                new DeploymentLogCurrentState.Component("shipping-api", true, List.of(
                        cell("REF", "1.2.0", "s1", DeploymentLogDrift.MISSING_NEXT_STAGE),
                        cell("PROD", "1.1.0", "s2", DeploymentLogDrift.NONE),
                        // An environment the site does not know has no column.
                        cell("QA", "1.3.0", "q1", null))),
                new DeploymentLogCurrentState.Component("shipping-worker", true, List.of(
                        cell("ref", "0.4.0", "s3", null))))));

        SystemOverview overview = overviewOfShipping();

        assertThat(overview.environments()).containsExactly(DEV, REF, PROD);
        assertThat(overview.rows().shown()).extracting(Row::component)
                .describedAs("shipping-ui is listed by the index and deployed nowhere")
                .containsExactly("shipping-api", "shipping-worker");
        assertThat(overview.rows().shown().getFirst().cells()).extracting(cell -> cell == null ? null : cell.version())
                .containsExactly(null, "1.2.0", "1.1.0");
        assertThat(overview.rows().shown().getFirst().cells().get(1).drift())
                .isEqualTo(DeploymentLogDrift.MISSING_NEXT_STAGE);
        assertThat(overview.rows().isCut()).isFalse();
    }

    /** Development environments are not compared, whatever the docs API marked. */
    @Test
    void systemOverview_whenADevelopmentCellIsMarked_thenItHasNoDrift() {
        stored.currentState(new DeploymentLogCurrentState("Shipping", List.of(
                new DeploymentLogCurrentState.Component("shipping-api", true, List.of(
                        cell("DEV", "1.3.0", "d1", DeploymentLogDrift.LOWER_NEXT_STAGE),
                        cell("REF", "1.3.0", "s1", DeploymentLogDrift.CONSISTENT))))));

        List<DeploymentLogViews.Cell> cells = overviewOfShipping().rows().shown().getFirst().cells();

        assertThat(cells.get(0).version()).isEqualTo("1.3.0");
        assertThat(cells.get(0).drift()).isNull();
        assertThat(cells.get(1).drift()).isEqualTo(DeploymentLogDrift.CONSISTENT);
    }

    /** What runs is shown however long ago it was deployed: the current state is exempt from the time window. */
    @Test
    void systemOverview_whenAComponentWasDeployedBeforeTheTimeWindow_thenItsCellIsShownAllTheSame() {
        stored.currentState(new DeploymentLogCurrentState("Shipping", List.of(
                new DeploymentLogCurrentState.Component("shipping-api", true, List.of(
                        new DeploymentLogCurrentState.Cell("PROD", "0.9.0", daysAgo(800), "old", null))))));

        assertThat(overviewOfShipping().rows().shown().getFirst().cells().get(2))
                .extracting(DeploymentLogViews.Cell::version, DeploymentLogViews.Cell::deployedAt)
                .containsExactly("0.9.0", daysAgo(800));
    }

    /**
     * By default only the components running somewhere are listed, as in Confluence: the systems index also lists
     * components that only ever had configuration or infrastructure deployments.
     */
    @Test
    void systemOverview_thenOnlyTheComponentsRunningSomewhereAreListed() {
        stored.currentState(new DeploymentLogCurrentState("Shipping", List.of(
                new DeploymentLogCurrentState.Component("shipping-api", true, List.of(
                        cell("REF", "1.2.0", "s1", null))))));

        assertThat(overviewOfShipping().rows().shown()).extracting(Row::component).containsExactly("shipping-api");
    }

    /** An instance that wants every component of the index switches the undeployed ones on: they get empty rows. */
    @Test
    void systemOverview_whenUndeployedComponentsAreIncluded_thenEveryComponentOfTheIndexHasARow() {
        properties.getSystemOverview().setIncludeUndeployed(true);
        stored.currentState(new DeploymentLogCurrentState("Shipping", List.of(
                new DeploymentLogCurrentState.Component("shipping-api", true, List.of(
                        cell("REF", "1.2.0", "s1", null))))));

        List<Row> rows = overviewOfShipping().rows().shown();

        assertThat(rows).extracting(Row::component).contains("shipping-api").hasSizeGreaterThan(1);
        assertThat(rows.stream().filter(row -> !row.component().equals("shipping-api")))
                .allSatisfy(row -> assertThat(row.cells()).containsOnlyNulls());
    }

    @Test
    void systemOverview_whenThereAreMoreComponentsThanRows_thenTheListIsCutAndSaysHowMany() {
        properties.getSystemOverview().setMaxComponentRows(1);
        properties.getSystemOverview().setIncludeUndeployed(true);

        Listing<Row> rows = overviewOfShipping().rows();

        assertThat(rows.shown()).extracting(Row::component).containsExactly("shipping-api");
        assertThat(rows.total()).isEqualTo(2);
        assertThat(rows.more()).isOne();
    }

    @Test
    void history_thenTheNewestDeploymentsWithinTheMaximumAndHowManyThereAre() {
        properties.getHistory().setMaxRows(2);
        stored.deployments(
                entry("s1", "Shipping", "shipping-api", "REF", daysAgo(3)),
                entry("s2", "Shipping", "shipping-api", "REF", daysAgo(1)),
                entry("s3", "Shipping", "shipping-worker", "REF", daysAgo(2)),
                entry("s4", "Shipping", "shipping-api", "PROD", daysAgo(1)),
                entry("s5", "Shipping", "shipping-api", "REF", daysAgo(400)));
        DeploymentLogPages pages = pages();
        DeploymentLogSitePlan plan = pages.plan(NOW);

        Listing<DeploymentLogEntry> history = pages.history(plan, plan.system("Shipping").orElseThrow(), REF);

        assertThat(history.shown()).extracting(DeploymentLogEntry::externalId).containsExactly("s2", "s3");
        assertThat(history.total()).isEqualTo(3);
    }

    @Test
    void stage_thenTheRecentDeploymentsOfEverySystemOnTheEnvironmentWithinTheOverviewPeriod() {
        properties.getOverview().setMaxRows(1);
        stored.deployments(
                entry("s1", "Shipping", "shipping-api", "REF", daysAgo(1)),
                entry("o1", "orders", "orders-api", "REF", daysAgo(2)),
                entry("o2", "orders", "orders-api", "REF", daysAgo(10)));
        DeploymentLogPages pages = pages();

        Listing<DeploymentLogEntry> ref = pages.stage("REF", NOW).orElseThrow().deployments();

        assertThat(pages.stageSince(NOW)).isEqualTo(startOfTheDay(7));
        assertThat(ref.shown()).extracting(DeploymentLogEntry::externalId).containsExactly("s1");
        assertThat(ref.total()).describedAs("the one ten days ago is not counted").isEqualTo(2);
        assertThat(pages.stage("PROD", NOW).orElseThrow().deployments().shown()).isEmpty();
    }

    /** A stage the Deployment Log Service does not list has no page, and nothing is answered for it. */
    @Test
    void stage_whenTheEnvironmentIsNotListed_thenNothing() {
        stored.deployments(entry("s1", "Shipping", "shipping-api", "QA", daysAgo(1)));
        DeploymentLogPages pages = pages();

        assertThat(pages.stage("QA", NOW)).isEmpty();
        assertThat(pages.stage(" ", NOW)).isEmpty();
        assertThat(pages.stage(null, NOW)).isEmpty();
    }

    /** A deployment stored under another case than its stage is counted there, and so listed there too. */
    @Test
    void historyAndStages_whenTheEnvironmentIsStoredInAnotherCase_thenItIsListedOnItsStage() {
        stored.deployments(entry("s1", "Shipping", "shipping-api", "ref", daysAgo(1)),
                entry("s2", "Shipping", "shipping-api", "REF", daysAgo(2)));
        DeploymentLogPages pages = pages();
        DeploymentLogSitePlan plan = pages.plan(NOW);

        Listing<DeploymentLogEntry> history = pages.history(plan, plan.system("Shipping").orElseThrow(), REF);
        DeploymentLogPages.StageList ref = pages.stage("ref", NOW).orElseThrow();
        Listing<DeploymentLogEntry> stage = ref.deployments();

        assertThat(history.shown()).extracting(DeploymentLogEntry::externalId).containsExactly("s1", "s2");
        assertThat(history.total()).isEqualTo(2);
        assertThat(stage.shown()).extracting(DeploymentLogEntry::externalId).containsExactly("s1", "s2");
        assertThat(stage.total()).isEqualTo(2);
        assertThat(ref.environment()).describedAs("as the Deployment Log Service lists it").isEqualTo("REF");
    }

    /** The overview per stage is never longer than the time window, whatever its own period says. */
    @Test
    void stageSince_whenItsOwnPeriodIsLongerThanTheTimeWindow_thenTheWindowLimitsIt() {
        properties.setMaxAge(java.time.Period.ofDays(3));
        DeploymentLogPages pages = pages();

        assertThat(pages.stageSince(NOW)).isEqualTo(startOfTheDay(3));
    }

    @Test
    void components_thenTheVersionsWithinTheWindowNewestFirstWithinTheLimits() {
        properties.getFlow().setMaxVersions(1);
        properties.getFlow().setMaxDeploymentsPerVersion(1);
        stored.deployments(
                entry("s1", "Shipping", "shipping-api", "REF", daysAgo(1)),
                entry("s3", "Shipping", "shipping-worker", "REF", daysAgo(3)))
                .versionFlows(new DeploymentLogVersionFlows("Shipping", List.of(
                        new DeploymentLogVersionFlows.Component("shipping-api", List.of(
                                version("1.1.0", daysAgo(2), flowDeployment("s2", "PROD", daysAgo(2))),
                                version("1.2.0", daysAgo(1), flowDeployment("s0", "DEV", daysAgo(1).minusSeconds(3600)),
                                        flowDeployment("s1", "REF", daysAgo(1))),
                                // Deployed only outside the time window: not listed, and not counted.
                                version("0.9.0", daysAgo(500), flowDeployment("s9", "PROD", daysAgo(500))))))));
        DeploymentLogPages pages = pages();
        DeploymentLogSitePlan plan = pages.plan(NOW);

        Map<String, ComponentPage> components = pages.components(plan, plan.system("Shipping").orElseThrow());

        assertThat(components).containsOnlyKeys("shipping-api", "shipping-worker");
        ComponentPage api = components.get("shipping-api");
        assertThat(api.versionFlowStart()).isEqualTo("DEV");
        assertThat(api.versions().shown()).extracting(VersionView::name).containsExactly("1.2.0");
        assertThat(api.versions().total()).isEqualTo(2);
        VersionView newest = api.versions().shown().getFirst();
        assertThat(newest.latency()).isEqualTo(Duration.ofHours(30));
        assertThat(newest.deployments().shown()).extracting(DeploymentLogVersionFlows.Deployment::externalId)
                .containsExactly("s1");
        assertThat(newest.deployments().more()).isOne();
        assertThat(api.stages()).describedAs("the stages of the version flows").containsExactly("DEV", "REF", "PROD");
        assertThat(components.get("shipping-worker").versions().shown()).describedAs("no version flows stored")
                .isEmpty();
    }

    /**
     * The diagram shows the stages the version flows run between, and a stage outside them only where a shown
     * deployment ran on it - in staging order, and one the environments do not name last.
     */
    @Test
    void diagramStages_thenTheRangeOfTheVersionFlowsAndTheStagesDeployedTo() {
        Environment abn = new Environment("ABN", 3, false, false);
        Environment prod = new Environment("PROD", 4, false, true);
        DeploymentLogEnvironments environments = new DeploymentLogEnvironments(List.of(prod, DEV, REF, abn),
                "REF", "ABN");
        List<VersionView> versions = List.of(
                versionView("1.1.0", flowDeployment("a", "QA", daysAgo(2)), flowDeployment("b", "prod", daysAgo(2))),
                versionView("1.0.0", flowDeployment("c", "REF", daysAgo(3))));

        assertThat(DeploymentLogPages.diagramStages(environments, versions))
                .containsExactly("REF", "ABN", "PROD", "QA");
        assertThat(DeploymentLogPages.diagramStages(new DeploymentLogEnvironments(List.of(REF, DEV), null, null),
                List.of())).describedAs("no version flows: every stage").containsExactly("DEV", "REF");
    }

    /**
     * A project's view lists the issues deployed within the activity period: those not yet productive first,
     * then the most recently deployed, then by key as people count them.
     */
    @Test
    void project_thenTheActiveIssuesNotYetProductiveFirst() {
        stored.jiraProjects("ORD")
                .jiraIssues(issues("ORD", issue("ORD-9", "PROD", daysAgo(1)), issue("ORD-12", "REF", daysAgo(2)),
                        issue("ORD-10", "REF", daysAgo(2)), issue("ORD-11", "DEV", daysAgo(40))));
        DeploymentLogPages pages = pages();
        DeploymentLogSitePlan plan = pages.plan(NOW);

        ProjectPages project = pages.project(plan, plan.projects().getFirst());

        assertThat(project.view().issues().shown()).extracting(row -> row.issue().key(), IssueRow::productive)
                .containsExactly(tuple("ORD-10", false), tuple("ORD-12", false), tuple("ORD-9", true));
        assertThat(project.view().issues().shown()).allMatch(row -> row.page() != null);
        assertThat(project.issues()).describedAs("an issue inactive for 40 days still has its view")
                .extracting(view -> view.issue().key()).contains("ORD-11");
    }

    @Test
    void project_whenAnIssueHasMoreDeploymentsThanRows_thenTheNewestWithinTheWindowAreListed() {
        properties.getIssues().setMaxRows(1);
        stored.deployments(
                entry("d1", "orders", "orders-api", "REF", daysAgo(1)),
                entry("d2", "orders", "orders-api", "DEV", daysAgo(3)),
                entry("d3", "orders", "orders-api", "PROD", daysAgo(500)))
                .jiraProjects("ORD")
                .jiraIssues(issues("ORD", new DeploymentLogJiraIssues.Issue("ORD-9", null, "REF", null,
                        new DeploymentLogJiraIssues.LatestDeployment("d1", daysAgo(1)),
                        List.of("d2", "d1", "d3", "unknown"))));
        DeploymentLogPages pages = pages();
        DeploymentLogSitePlan plan = pages.plan(NOW);

        IssueView view = pages.project(plan, plan.projects().getFirst()).issues().getFirst();

        assertThat(view.deployments().shown()).extracting(DeploymentLogEntry::externalId).containsExactly("d1");
        assertThat(view.deployments().total()).isEqualTo(2);
    }

    /** The details link to the pages the plan gives a page: the system, the component and the issues with a view. */
    @Test
    void linkLookup_thenThePagesOfTheSystemTheComponentAndTheIssuesThatHaveOne() {
        stored.deployments(entry("s1", "Shipping", "shipping-api", "REF", daysAgo(1), "ORD-9", "NOPE-1"))
                .jiraProjects("ORD")
                .jiraIssues(issues("ORD", issue("ORD-9", "REF", daysAgo(1))));

        DeploymentLogLinkLookup lookup = DeploymentLogLinkLookup.of(pages().plan(NOW));

        assertThat(lookup.generatedAt()).isEqualTo(NOW);
        assertThat(lookup.linksOf("Shipping", "shipping-api", List.of("ORD-9", "NOPE-1")))
                .isEqualTo(new DeploymentLogLinks("/systems/shipping/", "/systems/shipping/components/shipping-api/",
                        Map.of("ORD-9", "/changes/ord/ord-9/")));
        assertThat(lookup.linksOf("catalog", "catalog-api", List.of())).isEqualTo(DeploymentLogLinks.NONE);
    }

    /**
     * Each part's lookup holds the pages that part publishes, and the parts together hold every page the whole
     * site links to: a page only one part adds is linked once that part is published.
     */
    @Test
    void linkLookupOfAPart_thenItsOwnPages_andThePartsTogetherTheWholeSite() {
        stored.deployments(entry("s1", "Shipping", "shipping-api", "REF", daysAgo(1), "ORD-9"),
                        entry("o1", "orders", "orders-api", "PROD", daysAgo(2), "SHIP-3"))
                .jiraProjects("ORD", "SHIP")
                .jiraIssues(issues("ORD", issue("ORD-9", "REF", daysAgo(1))))
                .jiraIssues(issues("SHIP", issue("SHIP-3", "PROD", daysAgo(2))));
        DeploymentLogSitePlan plan = pages().plan(NOW);
        PlannedSystem shipping = plan.system("shipping").orElseThrow();
        DeploymentLogSitePlan.PlannedProject ord = plan.projects().getFirst();

        assertThat(DeploymentLogLinkLookup.ofSystem(plan, shipping)).isEqualTo(new DeploymentLogLinkLookup(NOW,
                Map.of("shipping", "/systems/shipping/"),
                Map.of("shipping", Map.of("shipping-api", "/systems/shipping/components/shipping-api/")), Map.of()));
        assertThat(DeploymentLogLinkLookup.ofProject(plan, ord)).isEqualTo(
                new DeploymentLogLinkLookup(NOW, Map.of(), Map.of(), Map.of("ord-9", "/changes/ord/ord-9/")));

        List<DeploymentLogLinkLookup> parts = new ArrayList<>();
        parts.add(DeploymentLogLinkLookup.none(NOW));
        plan.systems().forEach(system -> parts.add(DeploymentLogLinkLookup.ofSystem(plan, system)));
        plan.projects().forEach(project -> parts.add(DeploymentLogLinkLookup.ofProject(plan, project)));
        assertThat(DeploymentLogLinkLookup.merged(parts)).isEqualTo(DeploymentLogLinkLookup.of(plan));
    }

    @Test
    void compareIssueKeys_thenByProjectAndThenByNumber() {
        List<String> keys = new ArrayList<>(List.of("ORD-10", "SHIP-2", "ORD-9", "ORD-100", "odd"));

        keys.sort(DeploymentLogPages::compareIssueKeys);

        assertThat(keys).containsExactly("ORD-9", "ORD-10", "ORD-100", "SHIP-2", "odd");
    }

    private SystemOverview overviewOfShipping() {
        DeploymentLogPages pages = pages();
        DeploymentLogSitePlan plan = pages.plan(NOW);
        return pages.systemOverview(plan, plan.system("Shipping").orElseThrow());
    }

    private DeploymentLogPages pages() {
        Clock clock = Clock.fixed(NOW, ZURICH);
        return new DeploymentLogPages(stored, stored.deployments, stored, properties, clock,
                new DeploymentLogActiveProjects(stored, stored, properties, clock));
    }

    private static Instant daysAgo(int days) {
        return NOW.minus(Duration.ofDays(days));
    }

    /** Where a window of so many days starts: at midnight, in the zone of the clock. */
    private static Instant startOfTheDay(int days) {
        return NOW.atZone(ZURICH).toLocalDate().minusDays(days).atStartOfDay(ZURICH).toInstant();
    }

    private static DeploymentLogSystems.SystemEntry system(String name, String group, String... components) {
        return new DeploymentLogSystems.SystemEntry(name, group, List.of(), Arrays.stream(components)
                .map(component -> new DeploymentLogSystems.ComponentEntry(component, true)).toList());
    }

    static DeploymentLogEntry entry(String externalId, String system, String component, String environment,
                                    Instant startedAt, String... jiraKeys) {
        return new DeploymentLogEntry(externalId, false, "SUCCESS", startedAt, startedAt.plusSeconds(90), "ci",
                system, component, environment, List.of("CODE"), "1.0.0", List.of(jiraKeys));
    }

    private static DeploymentLogCurrentState.Cell cell(String environment, String version, String externalId,
                                                       DeploymentLogDrift drift) {
        return new DeploymentLogCurrentState.Cell(environment, version, daysAgo(1), externalId, drift);
    }

    private static DeploymentLogVersionFlows.Version version(String name, Instant latest,
                                                             DeploymentLogVersionFlows.Deployment... deployments) {
        return new DeploymentLogVersionFlows.Version(name, latest, deployments.length > 1 ? Duration.ofHours(30) : null,
                List.of(), List.of(deployments));
    }

    private static VersionView versionView(String name, DeploymentLogVersionFlows.Deployment... deployments) {
        return new VersionView(name, null, null, List.of(), new Listing<>(List.of(deployments), deployments.length));
    }

    private static DeploymentLogVersionFlows.Deployment flowDeployment(String externalId, String environment,
                                                                       Instant startedAt) {
        return new DeploymentLogVersionFlows.Deployment(externalId, environment, startedAt, "SUCCESS", "STAGED",
                List.of());
    }

    private static DeploymentLogJiraIssues issues(String project, DeploymentLogJiraIssues.Issue... issues) {
        return new DeploymentLogJiraIssues(project, List.of(issues));
    }

    private static DeploymentLogJiraIssues.Issue issue(String key, String reached, Instant latest) {
        return new DeploymentLogJiraIssues.Issue(key, null, reached, null,
                new DeploymentLogJiraIssues.LatestDeployment(key + "-latest", latest), List.of());
    }

    private static org.assertj.core.groups.Tuple tuple(Object... values) {
        return org.assertj.core.groups.Tuple.tuple(values);
    }
}
