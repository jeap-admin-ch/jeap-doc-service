package ch.admin.bit.jeap.doc.web.site.browser;

import ch.admin.bit.jeap.doc.domain.DocumentationBuildRunner;
import ch.admin.bit.jeap.doc.domain.DocumentationBuildTrigger;
import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.ComponentType;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedComponent;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.governance.GovernanceResource;
import ch.admin.bit.jeap.doc.domain.governance.GovernanceResourceKind;
import ch.admin.bit.jeap.doc.domain.governance.GovernanceResourceRef;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository;
import ch.admin.bit.jeap.doc.domain.port.GovernanceResourceRepository;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static ch.admin.bit.jeap.doc.web.site.browser.SiteBrowserTestBase.BUSY_COMPONENT;
import static ch.admin.bit.jeap.doc.web.site.browser.SiteBrowserTestBase.CHANGING_COMPONENT;
import static ch.admin.bit.jeap.doc.web.site.browser.SiteBrowserTestBase.CHANGING_SYSTEM;
import static ch.admin.bit.jeap.doc.web.site.browser.SiteBrowserTestBase.DEPLOYMENT_SITE;
import static ch.admin.bit.jeap.doc.web.site.browser.SiteBrowserTestBase.REACTING_COMPONENT;
import static ch.admin.bit.jeap.doc.web.site.browser.SiteBrowserTestBase.REACTING_SYSTEM;

/**
 * What the deployment-log and the governance import store, for the classes that show it: the excerpts on the
 * fixture's architecture pages, and the deployment site those excerpts link into.
 * <p>
 * <b>Stored per class and removed after it</b>, as the imports would store it: the web integration tests share
 * the database, and other classes store deployment logs and scoring runs of their own under the same keys. The
 * classes on the fixture that do not use this one never see an excerpt.
 * <p>
 * <b>The deployment site is generated once per JVM</b>, through the runner, from all of it. Its pages are what the
 * excerpts link to, and the links are answered from what its publication recorded.
 * <p>
 * The data is keyed to the fixture's systems of {@link SiteBrowserTestBase}: {@code shipping} has deployments
 * and a score, {@code billing} has neither, and {@code returns} is for the tests that store more. The deployment
 * site's own system, {@code orders}, is not one of the fixture's systems with an excerpt.
 * <p>
 * A helper rather than a further base class: the context cache tells test classes apart by the depth of their
 * hierarchy, so one more level would start a context of its own.
 */
final class ImportedData {

    /** What every external ID stored here starts with, so that the class can remove what it stored. */
    static final String PREFIX = "browser-dl-";

    static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    // ---- The deployment log of the fixture's systems ----

    /** Built on 18.11., so the excerpt shortens it. */
    static final String BUILT_VERSION = "1.3.0-20261118090000";
    /** A version with a commit hash: one word, wider than a column of the excerpt. */
    static final String HASHED_VERSION = "2.0.0-9e6d1afc2b79b8605c9435c538d46851b07f2b37";
    static final Instant ON_PROD = NOW.minus(10, ChronoUnit.DAYS);
    static final Instant ON_REF = NOW.minus(2, ChronoUnit.DAYS);
    static final Instant FAILED = NOW.minus(1, ChronoUnit.DAYS);
    static final Instant RUNNING = NOW.minus(1, ChronoUnit.HOURS);
    static final Instant PRINTER_ON_PROD = NOW.minus(5, ChronoUnit.DAYS);
    static final Instant CHANGING_ON_REF = NOW.minus(3, ChronoUnit.DAYS);

    /** The system of the deployment log that files {@link #BUSY_COMPONENT}, beside {@code shipping}. */
    static final String OPS_SYSTEM = "ops-shipping";

    // ---- The deployment site's own system, with a fully detailed deployment ----

    static final String SITE_SYSTEM = "orders";
    static final String SITE_COMPONENT = "orders-api";

    /** Recent, so that the site lists the deployment and its component has a page to link to. */
    static final Instant STARTED_AT = NOW.minus(Duration.ofHours(2));
    static final String EXTERNAL_ID = PREFIX + "orders-api-PROD-1";
    static final String EARLIER_ID = PREFIX + "orders-api-DEV-1";
    private static final String FAILED_ID = PREFIX + "orders-api-DEV-0";

    /** Enough components for the current state to get a filter, which a table of more than 15 rows gets. */
    static final int MORE_COMPONENTS = 16;

    /**
     * A system no index lists, with more runs on DEV than a table shows without a filter. A stage lists every
     * deployment of its environment, so its page gets the filter; nothing else of the site has a page for it.
     */
    static final String UNLISTED_SYSTEM = "batch";
    static final int UNLISTED_RUNS = 16;

    /** Upstream text, which the page shows as text. */
    static final String MARKUP = "<b data-injected>not bold</b>";

    /** What the deployment pages in Confluence did not show, which the read API does not publish. */
    static final String UNPUBLISHED = "unpublished-upstream-value";

    // ---- The governance data ----

    /** Only in the governance excerpt, so a search for it can only find the excerpt. */
    static final String COMMENT = "Signature is not enforced for consumption";
    private static final LocalDate TODAY = LocalDate.now();
    private static final String SCORED_AT = "2026-10-22T06:45:21Z";

    private static final int TICKS_UNTIL_BUILT = 20;

    // ---- The landscape the live "Last seen" of the fixture's component pages reads ----

    /** The environment the fixture's main tree documents, whose component pages ask when they were last seen. */
    static final String SIGHTED_ENVIRONMENT = "prod";

    /** When {@code shipping-dispatch} was last seen: three weeks ago, so its page warns that it is stale. */
    static final ZonedDateTime LAST_SEEN = NOW.minus(Duration.ofDays(21)).atZone(ZoneId.systemDefault());

    /** The class the data is stored for: once per class, and removed after it. */
    private static Class<?> storedFor;

    private static boolean deploymentSiteBuilt;

    private final DocumentationBuildRunner runner;
    private final DocumentationBuildTrigger trigger;
    private final DocumentationBuildRequestRepository requests;
    private final DeploymentLogResourceRepository deploymentLogResources;
    private final DeploymentLogDeploymentRepository deploymentLog;
    private final GovernanceResourceRepository governance;
    private final ArchitectureModelRepository models;

    ImportedData(ApplicationContext context) {
        runner = context.getBean(DocumentationBuildRunner.class);
        trigger = context.getBean(DocumentationBuildTrigger.class);
        requests = context.getBean(DocumentationBuildRequestRepository.class);
        deploymentLogResources = context.getBean(DeploymentLogResourceRepository.class);
        deploymentLog = context.getBean(DeploymentLogDeploymentRepository.class);
        governance = context.getBean(GovernanceResourceRepository.class);
        models = context.getBean(ArchitectureModelRepository.class);
    }

    /**
     * Stores the data for the given class, the first time it asks, and generates the deployment site, the first
     * time any class asks.
     */
    void prepareFor(Class<?> testClass) {
        if (!testClass.equals(storedFor)) {
            storeTheDeploymentLog();
            storeTheScoringRun(64, "DOWN");
            storeTheSightings();
            storedFor = testClass;
        }
        synchronized (ImportedData.class) {
            if (!deploymentSiteBuilt) {
                buildTheDeploymentSite();
                deploymentSiteBuilt = true;
            }
        }
    }

    /**
     * Everything but what the deployment site's publication recorded, which outlives the class: the site is
     * generated once per JVM, and its links are answered from that record.
     */
    static void forget(ApplicationContext context) {
        JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
        GovernanceResourceRepository governance = context.getBean(GovernanceResourceRepository.class);
        jdbc.update("delete from deploymentlog_deployment where external_id like ?", PREFIX + "%");
        jdbc.update("delete from deploymentlog_day d where not exists "
                    + "(select 1 from deploymentlog_deployment x where x.day = d.day)");
        jdbc.update("delete from deploymentlog_resource where kind in (?, ?, ?, ?, ?, ?)",
                DeploymentLogResourceKind.ENVIRONMENTS.name(), DeploymentLogResourceKind.SYSTEMS_INDEX.name(),
                DeploymentLogResourceKind.CURRENT_STATE.name(), DeploymentLogResourceKind.JIRA_PROJECTS_INDEX.name(),
                DeploymentLogResourceKind.JIRA_ISSUES.name(), DeploymentLogResourceKind.VERSION_FLOWS.name());
        List<GovernanceResourceRef> stored = new ArrayList<>();
        for (GovernanceResourceKind kind : GovernanceResourceKind.values()) {
            stored.addAll(governance.findRefs(kind));
        }
        governance.remove(stored);
        context.getBean(ArchitectureModelRepository.class)
                .replace(SIGHTED_ENVIRONMENT, ArchitectureModel.empty(), NOW);
        storedFor = null;
    }

    /**
     * The one component whose sighting a page reads, stored as the model import stores it. The fixture's pages
     * are generated from a landscape of their own; this is only what the live endpoint answers from.
     */
    private void storeTheSightings() {
        DocumentedComponent dispatch = new DocumentedComponent(REACTING_COMPONENT, REACTING_COMPONENT, null,
                ComponentType.SELF_CONTAINED_SYSTEM, null, null, LAST_SEEN, List.of(), null, null, null);
        models.replace(SIGHTED_ENVIRONMENT, ArchitectureModel.of(List.of(new DocumentedSystem(REACTING_SYSTEM,
                REACTING_SYSTEM, null, List.of(), null, List.of(dispatch), List.of(), List.of()))), NOW);
    }

    /**
     * As the deployment-log import asks for it. A pass of the runner builds everything owed, whichever site
     * asked; anything else owed here would be a site generation no test reads, so it is taken off the queue.
     */
    private void buildTheDeploymentSite() {
        trigger.requestBecauseTheDeploymentLogWasReconciled();
        requests.pending().stream()
                .filter(request -> !request.site().equals(DEPLOYMENT_SITE))
                .forEach(request -> requests.claim(request.part()));
        for (int tick = 0; tick < TICKS_UNTIL_BUILT; tick++) {
            if (owed().isEmpty()) {
                return;
            }
            runner.runOnce();
        }
        throw new AssertionError("Still owed a build after %d ticks: %s".formatted(TICKS_UNTIL_BUILT, owed()));
    }

    private List<String> owed() {
        return requests.pending().stream()
                .filter(request -> request.site().equals(DEPLOYMENT_SITE))
                .map(request -> request.site() + "/" + request.part().part())
                .toList();
    }

    // ------------------------------------------------------------------------------------------------------
    // The deployment log.
    // ------------------------------------------------------------------------------------------------------

    /**
     * The deployment log as its import stores it.
     * <ul>
     *     <li>{@code shipping-dispatch} runs on REF and PROD - a newer version on REF - with four deployments in
     *     every state and an undeployment on DEV, five in all.</li>
     *     <li>{@code shipping-label-printer} runs on PROD only, and is filed under another system of the
     *     deployment log.</li>
     *     <li>{@code returns-intake} runs on REF.</li>
     *     <li>The deployment site's own {@code orders}: a component with a fully detailed deployment and a version
     *     flow, and enough further components for its table to get a filter.</li>
     * </ul>
     * {@code billing-settlement} is in none of it.
     */
    private void storeTheDeploymentLog() {
        store(DeploymentLogResourceKind.ENVIRONMENTS, null, """
                {"environments": [{"name": "DEV", "stagingOrder": 1, "development": true},
                                  {"name": "REF", "stagingOrder": 2},
                                  {"name": "PROD", "stagingOrder": 3, "productive": true}],
                 "versionFlowStart": "DEV", "versionFlowEnd": "PROD"}""");
        StringBuilder more = new StringBuilder();
        StringBuilder moreState = new StringBuilder();
        for (int index = 1; index <= MORE_COMPONENTS; index++) {
            more.append(", {\"name\": \"orders-worker-%02d\", \"active\": true}".formatted(index));
            moreState.append("""
                    , {"name": "orders-worker-%02d", "active": true, "environments": [
                       {"environment": "PROD", "version": "1.%d.0", "drift": "MISSING_NEXT_STAGE"}]}"""
                    .formatted(index, index));
        }
        store(DeploymentLogResourceKind.SYSTEMS_INDEX, null, """
                {"systems": [{"name": "%s", "group": "Sales",
                              "components": [{"name": "%s", "active": true}%s]},
                             {"name": "%s", "components": [{"name": "%s", "active": true}]},
                             {"name": "%s", "components": [{"name": "%s", "active": true}]},
                             {"name": "%s", "components": [{"name": "%s", "active": true}]}]}"""
                .formatted(SITE_SYSTEM, SITE_COMPONENT, more, REACTING_SYSTEM, REACTING_COMPONENT, OPS_SYSTEM,
                        BUSY_COMPONENT, CHANGING_SYSTEM, CHANGING_COMPONENT));

        storeTheFixturesSystems();
        storeTheSitesOwnSystem(moreState);
    }

    private void storeTheFixturesSystems() {
        store(DeploymentLogResourceKind.CURRENT_STATE, REACTING_SYSTEM, """
                {"system": "%s", "components": [{"name": "%s", "active": true, "environments": [
                   {"environment": "REF", "version": "%s", "deployedAt": "%s", "externalId": "%sdispatch-REF-1",
                    "drift": "CONSISTENT"},
                   {"environment": "PROD", "version": "1.2.0", "deployedAt": "%s", "externalId": "%sdispatch-PROD-1",
                    "drift": "CONSISTENT"}]}]}""".formatted(REACTING_SYSTEM, REACTING_COMPONENT, BUILT_VERSION,
                ON_REF, PREFIX, ON_PROD, PREFIX));
        store(DeploymentLogResourceKind.CURRENT_STATE, OPS_SYSTEM, """
                {"system": "%s", "components": [{"name": "%s", "active": true, "environments": [
                   {"environment": "PROD", "version": "%s", "deployedAt": "%s", "externalId": "%sprinter-PROD-1",
                    "drift": "CONSISTENT"}]}]}""".formatted(OPS_SYSTEM, BUSY_COMPONENT, HASHED_VERSION,
                PRINTER_ON_PROD, PREFIX));
        store(DeploymentLogResourceKind.CURRENT_STATE, CHANGING_SYSTEM, """
                {"system": "%s", "components": [{"name": "%s", "active": true, "environments": [
                   {"environment": "REF", "version": "1.3.0", "deployedAt": "%s", "externalId": "%sintake-REF-1",
                    "drift": "CONSISTENT"}]}]}""".formatted(CHANGING_SYSTEM, CHANGING_COMPONENT, CHANGING_ON_REF,
                PREFIX));
        for (String system : List.of(REACTING_SYSTEM, OPS_SYSTEM, CHANGING_SYSTEM)) {
            store(DeploymentLogResourceKind.VERSION_FLOWS, system,
                    "{\"system\": \"%s\", \"components\": []}".formatted(system));
        }

        deployment(REACTING_SYSTEM, REACTING_COMPONENT, "dispatch-DEV-0", "SUCCESS", ON_PROD.minus(1, ChronoUnit.DAYS),
                "DEV", "1.0.0", true);
        deployment(REACTING_SYSTEM, REACTING_COMPONENT, "dispatch-PROD-1", "SUCCESS", ON_PROD, "PROD", "1.2.0", false);
        deployment(REACTING_SYSTEM, REACTING_COMPONENT, "dispatch-REF-1", "SUCCESS", ON_REF, "REF", BUILT_VERSION,
                false);
        deployment(REACTING_SYSTEM, REACTING_COMPONENT, "dispatch-REF-2", "FAILURE", FAILED, "REF", "1.3.1", false);
        deployment(REACTING_SYSTEM, REACTING_COMPONENT, "dispatch-PROD-2", "STARTED", RUNNING, "PROD", BUILT_VERSION,
                false);
        deployment(OPS_SYSTEM, BUSY_COMPONENT, "printer-PROD-1", "SUCCESS", PRINTER_ON_PROD, "PROD", "2.0.0", false);
        for (int run = 1; run <= UNLISTED_RUNS; run++) {
            deployment(UNLISTED_SYSTEM, "batch-job-%02d".formatted(run), "batch-DEV-%02d".formatted(run), "SUCCESS",
                    NOW.minus(run, ChronoUnit.HOURS), "DEV", "1.0.%d".formatted(run), false);
        }
        deployment(CHANGING_SYSTEM, CHANGING_COMPONENT, "intake-REF-1", "SUCCESS", CHANGING_ON_REF, "REF", "1.3.0",
                false);
    }

    /** The deployment site's own system: its details page, its current state, its version flow and its issue. */
    private void storeTheSitesOwnSystem(CharSequence moreState) {
        // The development cell is marked too, and is not compared all the same.
        store(DeploymentLogResourceKind.CURRENT_STATE, SITE_SYSTEM, """
                {"system": "%s", "components": [{"name": "%s", "active": true, "environments": [
                   {"environment": "DEV", "version": "2.5.0", "deployedAt": "%s",
                    "externalId": "%s", "drift": "LOWER_NEXT_STAGE"},
                   {"environment": "PROD", "version": "2.4.0", "deployedAt": "%s",
                    "externalId": "%s", "drift": "CONSISTENT"}]}%s]}"""
                .formatted(SITE_SYSTEM, SITE_COMPONENT, STARTED_AT.minusSeconds(3600), EARLIER_ID, STARTED_AT,
                        EXTERNAL_ID, moreState));
        // Two versions: one with a line through two deployments, one with a single point.
        store(DeploymentLogResourceKind.VERSION_FLOWS, SITE_SYSTEM, """
                {"system": "%s", "components": [{"name": "%s", "versions": [
                   {"name": "2.4.0", "latestDeploymentAt": "%s", "jiraIssues": [], "deployments": [
                      {"externalId": "%s", "environment": "PROD", "startedAt": "%s", "state": "SUCCESS",
                       "stagingType": "STAGED", "finalDeploymentEnvironments": []},
                      {"externalId": "%s", "environment": "DEV", "startedAt": "%s", "state": "SUCCESS",
                       "stagingType": "STAGED", "finalDeploymentEnvironments": ["PROD"]}]},
                   {"name": "2.3.1", "latestDeploymentAt": "%s", "jiraIssues": [], "deployments": [
                      {"externalId": "%s", "environment": "DEV", "startedAt": "%s", "state": "FAILURE",
                       "stagingType": "STAGED", "finalDeploymentEnvironments": []}]}]}]}"""
                .formatted(SITE_SYSTEM, SITE_COMPONENT, STARTED_AT, EXTERNAL_ID, STARTED_AT, EARLIER_ID,
                        STARTED_AT.minusSeconds(3600), STARTED_AT.minusSeconds(7200), FAILED_ID,
                        STARTED_AT.minusSeconds(7200)));
        store(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, null, """
                {"projects": [{"key": "ORD"}]}""");
        store(DeploymentLogResourceKind.JIRA_ISSUES, "ORD", """
                {"project": "ORD", "issues": [
                   {"key": "ORD-12", "url": "https://jira.example.com/browse/ORD-12",
                    "status": {"reached": "PROD"},
                    "latestDeployment": {"externalId": "%s", "startedAt": "%s"},
                    "deployments": ["%s"]}]}""".formatted(EXTERNAL_ID, STARTED_AT, EXTERNAL_ID));

        String detailed = """
                {"externalId": "%s", "kind": "DEPLOYMENT", "state": "SUCCESS", "message": %s,
                 "startedAt": "%s", "endedAt": "%s", "startedBy": "pipeline",
                 "system": "orders", "component": "orders-api", "environment": "PROD",
                 "sequence": "NEW", "deploymentTypes": ["CODE"],
                 "stagingType": "STAGED", "finalDeploymentEnvironments": ["%s"], "references": ["%s"],
                 "version": {"name": "2.4.0", "committedAt": "%s",
                             "versionControlUrl": "https://git.example.com/orders/commit/2.4.0",
                             "deploymentUnit": {"type": "DOCKER_IMAGE", "coordinates": "orders-api:2.4.0",
                                                "artifactRepositoryUrl": "https://registry.example.com/orders-api"}},
                 "target": {"type": "AWS", "url": "https://console.example.com", "details": "cluster: orders"},
                 "remedyChange": {"id": "CHG-7", "url": "https://changes.example.com/CHG-7"},
                 "links": [{"label": "Pipeline run", "url": "https://ci.example.com/run/7"}],
                 "buildJobLinks": [{"label": "Build", "url": "https://ci.example.com/build/42"}],
                 "properties": {"region": "north"},
                 "changelog": {"comment": "Two fixes", "comparedToVersion": "2.3.1",
                               "jiraIssues": [{"key": "ORD-12", "url": "https://jira.example.com/browse/ORD-12"}]},
                 "addedLater": "%s"}
                """.formatted(EXTERNAL_ID, "\"" + MARKUP.replace("\"", "\\\"") + "\"", STARTED_AT,
                STARTED_AT.plusSeconds(185), UNPUBLISHED, UNPUBLISHED, UNPUBLISHED, UNPUBLISHED);
        deploymentLog.store(new DeploymentLogDeployment(EXTERNAL_ID, LocalDate.ofInstant(STARTED_AT, ZoneOffset.UTC),
                "sha256:" + EXTERNAL_ID, SITE_SYSTEM, SITE_COMPONENT, "PROD", STARTED_AT,
                detailed.getBytes(StandardCharsets.UTF_8)), Instant.now());
    }

    /** One deployment of a component, as the import stores it. */
    void deployment(String system, String component, String id, String state, Instant startedAt,
                              String environment, String version, boolean undeployment) {
        String externalId = PREFIX + id;
        String json = """
                {"externalId": "%s", "kind": "%s", "state": "%s", "startedAt": "%s",
                 "system": "%s", "component": "%s", "environment": "%s", "version": {"name": "%s"}}
                """.formatted(externalId, undeployment ? "UNDEPLOYMENT" : "DEPLOYMENT", state, startedAt, system,
                component, environment, version);
        deploymentLog.store(new DeploymentLogDeployment(externalId, LocalDate.ofInstant(startedAt, ZoneOffset.UTC),
                "sha256:" + externalId, system, component, environment, startedAt,
                json.getBytes(StandardCharsets.UTF_8)), Instant.now());
    }

    private void store(DeploymentLogResourceKind kind, String key, String json) {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        deploymentLogResources.store(List.of(new DeploymentLogResource(kind, key,
                "\"" + kind + "-" + json.hashCode() + "\"", bytes, bytes.length, Instant.now())));
    }

    // ------------------------------------------------------------------------------------------------------
    // The governance data.
    // ------------------------------------------------------------------------------------------------------

    /**
     * A scoring run as the governance import stores it: the two indexes, the rules, and two systems.
     * {@code shipping-dispatch} fails two rules and complies with three; {@code shipping-label-printer} fails
     * none. {@link #CHANGING_SYSTEM} has the score given, and is the only thing a second run here changes.
     */
    void storeTheScoringRun(int changingScore, String changingTrend) {
        storeGovernance(GovernanceResourceKind.SYSTEMS_INDEX, null, """
                {"scoredAt": "%s", "trendPeriodDays": 30,
                 "systems": [{"name": "%s", "score": 72, "trend": "DOWN"},
                             {"name": "%s", "score": %d, "trend": "%s"}]}"""
                .formatted(SCORED_AT, REACTING_SYSTEM, CHANGING_SYSTEM, changingScore, changingTrend));
        storeGovernance(GovernanceResourceKind.RULES_INDEX, null, """
                {"scoredAt": "%s",
                 "rules": [{"ruleId": "signed-messages", "name": "Component Consumes Signed Messages",
                            "active": true, "weight": 3, "share": 50.0, "conformanceRate": 50, "trend": "STABLE",
                            "exemptionCount": 0},
                           {"ruleId": "dependencies-current", "name": "Dependencies are kept current",
                            "active": true, "weight": 3, "share": 50.0, "conformanceRate": 50, "trend": "STABLE",
                            "exemptionCount": 0}]}""".formatted(SCORED_AT));
        for (String rule : List.of("signed-messages", "dependencies-current")) {
            storeGovernance(GovernanceResourceKind.RULE, rule, """
                    {"ruleId": "%s", "name": "%s", "active": true, "explanation": "Why it matters.",
                     "weight": 3, "share": 50.0, "parameters": [], "exemptions": [], "systemRates": [],
                     "nonCompliantComponents": [], "gracePeriodComponents": []}""".formatted(rule,
                    rule.equals("signed-messages") ? "Component Consumes Signed Messages"
                            : "Dependencies are kept current"));
        }
        storeGovernance(GovernanceResourceKind.SYSTEM, REACTING_SYSTEM, """
                {"name": "%s", "score": 72, "trend": "DOWN", "history": %s,
                 "components": [
                   {"name": "%s", "score": 60, "trend": "DOWN", "history": %s,
                    "ruleStates": [
                      {"ruleId": "signed-messages", "name": "Component Consumes Signed Messages", "state": "FAIL",
                       "comment": "%s", "details": ["topic shipping-dispatched", "topic shipping-cancelled"],
                       "lastStatusChange": "2026-10-20T06:00:00Z"},
                      {"ruleId": "dependencies-current", "name": "Dependencies are kept current", "state": "FAIL",
                       "comment": "Three dependencies are older than 90 days", "details": [],
                       "lastStatusChange": "2026-10-01T06:00:00Z"},
                      {"ruleId": "a", "name": "A", "state": "OK"},
                      {"ruleId": "b", "name": "B", "state": "OK"},
                      {"ruleId": "c", "name": "C", "state": "OK"},
                      {"ruleId": "d", "name": "D", "state": "PAUSED"}]},
                   {"name": "%s", "score": 95, "trend": "STABLE", "history": [],
                    "ruleStates": [{"ruleId": "a", "name": "A", "state": "OK"}]}]}""".formatted(
                REACTING_SYSTEM, history(72), REACTING_COMPONENT, history(60), COMMENT, BUSY_COMPONENT));
        storeGovernance(GovernanceResourceKind.SYSTEM, CHANGING_SYSTEM, """
                {"name": "%s", "score": %d, "trend": "%s", "history": %s,
                 "components": [{"name": "%s", "score": %d, "trend": "%s", "history": [],
                                 "ruleStates": [{"ruleId": "a", "name": "A", "state": "OK"}]}]}""".formatted(
                CHANGING_SYSTEM, changingScore, changingTrend, history(changingScore), CHANGING_COMPONENT,
                changingScore, changingTrend));
    }

    private static String history(int today) {
        List<String> days = new ArrayList<>();
        for (int back = 19; back >= 0; back--) {
            days.add("{\"day\": \"%s\", \"score\": %d}".formatted(TODAY.minusDays(back),
                    back == 0 ? today : today + (back % 4)));
        }
        return "[" + String.join(", ", days) + "]";
    }

    private void storeGovernance(GovernanceResourceKind kind, String key, String json) {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        governance.store(new GovernanceResource(kind, key, "\"" + kind + "-" + json.hashCode() + "\"", bytes,
                bytes.length, Instant.now()));
    }
}
