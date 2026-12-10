package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DeploymentLogPresentationProperties;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEnvironments.Environment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSitePlan.IssuePage;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSitePlan.PlannedProject;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSitePlan.PlannedSystem;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.Cell;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.ComponentPage;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.IssueRow;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.IssueView;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.Listing;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.ProjectPages;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.ProjectView;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.Row;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.SystemOverview;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.VersionView;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigInteger;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the deployment site shows: which pages it has ({@link DeploymentLogSitePlan}), and what each of them lists
 * within the display limits.
 * <p>
 * Read from what the deployment-log import stored, never from the Deployment Log Service. Every period is counted
 * back from now, so the lists move with the time even when nothing was imported.
 */
@Slf4j
@Service
public class DeploymentLogPages {

    /** How long the details read API links by the same plan before it is computed again. */
    static final Duration PLAN_REUSE = Duration.ofMinutes(1);

    /** A Jira issue key: the project, a hyphen and the number. */
    private static final Pattern ISSUE_KEY = Pattern.compile("([A-Z][A-Z0-9_]*)-(\\d+)");

    private static final Comparator<DeploymentLogEntry> NEWEST_FIRST = Comparator
            .comparing(DeploymentLogEntry::startedAt, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(DeploymentLogEntry::externalId, Comparator.nullsLast(Comparator.reverseOrder()));

    private final DeploymentLogResourceRepository resources;
    private final DeploymentLogDeploymentRepository deployments;
    private final DeploymentLogResourceContent content;
    private final DeploymentLogPresentationProperties properties;
    private final Clock clock;

    private DeploymentLogSitePlan reusablePlan;

    public DeploymentLogPages(DeploymentLogResourceRepository resources, DeploymentLogDeploymentRepository deployments,
                              DeploymentLogResourceContent content, DeploymentLogPresentationProperties properties,
                              Clock clock) {
        properties.check();
        this.resources = resources;
        this.deployments = deployments;
        this.content = content;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * The plan of the site as of the given time. A build asks for it once, with the time it is generated at, and
     * writes every page from it.
     */
    public DeploymentLogSitePlan plan(Instant now) {
        Instant since = back(now, properties.getMaxAge());

        DeploymentLogEnvironments environments = environments();
        Map<String, String> environmentSlugs = DeploymentLogSlugs.of(
                environments.environments().stream().map(Environment::name).toList());

        DeploymentLogSystems index = read(DeploymentLogResourceKind.SYSTEMS_INDEX, null, content::systems)
                .orElseGet(DeploymentLogSystems::none);
        Map<String, List<DeploymentLogActivity>> activityBySystem = new HashMap<>();
        for (DeploymentLogActivity activity : deployments.activitySince(since)) {
            activityBySystem.computeIfAbsent(DeploymentLogSlugs.keyOf(activity.system()), key -> new ArrayList<>())
                    .add(activity);
        }

        Map<String, DeploymentLogSystems.SystemEntry> systemsByKey = new LinkedHashMap<>();
        index.systems().stream()
                .sorted(Comparator.comparing(system -> DeploymentLogSlugs.keyOf(system.name())))
                .forEach(system -> systemsByKey.putIfAbsent(DeploymentLogSlugs.keyOf(system.name()), system));
        Map<String, String> systemSlugs = DeploymentLogSlugs.of(systemsByKey.keySet());
        List<PlannedSystem> systems = systemsByKey.entrySet().stream()
                .map(entry -> planned(entry.getValue(), systemSlugs.get(entry.getKey()),
                        activityBySystem.getOrDefault(entry.getKey(), List.of())))
                .toList();

        List<String> projectKeys = read(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, null, content::jiraProjects)
                .orElse(List.of());
        Map<String, String> projectSlugs = DeploymentLogSlugs.of(projectKeys);
        List<PlannedProject> projects = projectSlugs.entrySet().stream()
                .map(entry -> new PlannedProject(projectKeyOf(projectKeys, entry.getKey()), entry.getValue()))
                .toList();

        return new DeploymentLogSitePlan(now, since, environments, environmentSlugs, systems, projects,
                issuePages(projects, since));
    }

    /**
     * A plan computed at most {@link #PLAN_REUSE} ago, for the details read API, which links on every view. Its
     * links may lead to a page the next build writes, or miss one a recent import added.
     */
    public synchronized DeploymentLogSitePlan recentPlan() {
        Instant now = clock.instant();
        if (reusablePlan == null || reusablePlan.generatedAt().plus(PLAN_REUSE).isBefore(now)
            || reusablePlan.generatedAt().isAfter(now)) {
            reusablePlan = plan(now);
        }
        return reusablePlan;
    }

    /** The current state of one system, within the row maximum. */
    public SystemOverview systemOverview(DeploymentLogSitePlan plan, PlannedSystem system) {
        List<Environment> columns = plan.environments().environments();
        Map<String, Row> rows = new LinkedHashMap<>();
        Optional<DeploymentLogCurrentState> state = read(DeploymentLogResourceKind.CURRENT_STATE, system.name(),
                content::currentState);
        for (DeploymentLogCurrentState.Component component : state.map(DeploymentLogCurrentState::components)
                .orElse(List.of())) {
            rows.putIfAbsent(DeploymentLogSlugs.keyOf(component.name()),
                    new Row(component.name(), cellsOf(component, columns)));
        }
        // A component the index lists and the current state does not runs nowhere.
        for (DeploymentLogSystems.ComponentEntry component : system.entry().components()) {
            List<Cell> none = new ArrayList<>();
            columns.forEach(column -> none.add(null));
            rows.putIfAbsent(DeploymentLogSlugs.keyOf(component.name()), new Row(component.name(), none));
        }
        List<Row> listed = rows.values().stream()
                .filter(row -> properties.getSystemOverview().isIncludeUndeployed()
                               || row.cells().stream().anyMatch(cell -> cell != null))
                .sorted(Comparator.comparing(row -> DeploymentLogSlugs.keyOf(row.component())))
                .toList();
        return new SystemOverview(system, columns,
                cut(listed, properties.getSystemOverview().getMaxComponentRows()));
    }

    /** The latest deployments of a system on one environment within the time window. */
    public Listing<DeploymentLogEntry> history(DeploymentLogSitePlan plan, PlannedSystem system,
                                               Environment environment) {
        List<DeploymentLogEntry> entries = entriesOf(deployments.latestOfSystem(system.name(), environment.name(),
                plan.since(), properties.getHistory().getMaxRows()));
        return new Listing<>(entries, system.historyDeployments(environment.name()));
    }

    /** When the overview per stage starts: its own period, at most the time window. */
    public Instant stageSince(DeploymentLogSitePlan plan) {
        Instant own = back(plan.generatedAt(), properties.getOverview().getMaxAge());
        return own.isAfter(plan.since()) ? own : plan.since();
    }

    /** The recent deployments of all systems on each environment, by environment name. */
    public Map<String, Listing<DeploymentLogEntry>> stages(DeploymentLogSitePlan plan) {
        Instant since = stageSince(plan);
        Map<String, Long> totals = new HashMap<>();
        for (DeploymentLogActivity activity : deployments.activitySince(since)) {
            totals.merge(DeploymentLogSlugs.keyOf(activity.environment()), activity.deployments(), Long::sum);
        }
        Map<String, Listing<DeploymentLogEntry>> stages = new LinkedHashMap<>();
        for (Environment environment : plan.environments().environments()) {
            List<DeploymentLogEntry> entries = entriesOf(deployments.latestOnEnvironment(environment.name(), since,
                    properties.getOverview().getMaxRows()));
            stages.put(environment.name(), new Listing<>(entries,
                    totals.getOrDefault(DeploymentLogSlugs.keyOf(environment.name()), 0L)));
        }
        return stages;
    }

    /**
     * The version flows of every component of the system that has a page, by the component's name folded to lower
     * case.
     */
    public Map<String, ComponentPage> components(DeploymentLogSitePlan plan, PlannedSystem system) {
        Map<String, DeploymentLogVersionFlows.Component> flows = new HashMap<>();
        read(DeploymentLogResourceKind.VERSION_FLOWS, system.name(), content::versionFlows)
                .ifPresent(stored -> stored.components().forEach(component ->
                        flows.putIfAbsent(DeploymentLogSlugs.keyOf(component.name()), component)));
        Map<String, String> names = componentNames(system);
        Map<String, ComponentPage> pages = new LinkedHashMap<>();
        for (String key : system.componentSlug().keySet().stream().sorted().toList()) {
            DeploymentLogVersionFlows.Component flow = flows.get(key);
            String name = flow != null ? flow.name() : names.getOrDefault(key, key);
            List<VersionView> versions = flow == null ? List.of() : versionsOf(flow, plan.since());
            Listing<VersionView> shown = cut(versions, properties.getFlow().getMaxVersions());
            pages.put(key, new ComponentPage(system, name, shown, plan.environments().versionFlowStart(),
                    plan.environments().versionFlowEnd(), diagramStages(plan.environments(), shown.shown())));
        }
        return pages;
    }

    /**
     * The stages of a component's diagram, in staging order: from the first stage of the version flows to the
     * last, every stage where they are not known, and any other stage a shown deployment ran on. A stage the
     * environments do not name comes last, in the order the deployments name it.
     */
    static List<String> diagramStages(DeploymentLogEnvironments environments, List<VersionView> versions) {
        Set<String> seen = new LinkedHashSet<>();
        versions.forEach(version -> version.deployments().shown().forEach(deployment -> {
            if (deployment.environment() != null) {
                seen.add(deployment.environment());
            }
        }));
        List<Environment> all = environments.environments();
        int start = indexOf(all, environments.versionFlowStart(), 0);
        int end = indexOf(all, environments.versionFlowEnd(), all.size() - 1);
        List<String> stages = new ArrayList<>();
        for (int index = 0; index < all.size(); index++) {
            String name = all.get(index).name();
            boolean inRange = start <= end && index >= start && index <= end;
            if (inRange || seen.stream().anyMatch(name::equalsIgnoreCase)) {
                stages.add(name);
            }
        }
        seen.stream()
                .filter(name -> stages.stream().noneMatch(name::equalsIgnoreCase))
                .forEach(stages::add);
        return stages;
    }

    private static int indexOf(List<Environment> environments, String name, int otherwise) {
        for (int index = 0; index < environments.size(); index++) {
            if (environments.get(index).name().equalsIgnoreCase(name)) {
                return index;
            }
        }
        return otherwise;
    }

    /** When an issue must have been deployed last to be listed on its project's view. */
    public Instant activitySince(DeploymentLogSitePlan plan) {
        Instant own = back(plan.generatedAt(), properties.getChanges().getActivityPeriod());
        return own.isAfter(plan.since()) ? own : plan.since();
    }

    /** The view of one project and the views of its issues. */
    public ProjectPages project(DeploymentLogSitePlan plan, PlannedProject project) {
        List<DeploymentLogJiraIssues.Issue> issues = read(DeploymentLogResourceKind.JIRA_ISSUES, project.key(),
                content::jiraIssues).map(DeploymentLogJiraIssues::issues).orElse(List.of());
        Instant activeSince = activitySince(plan);
        List<IssueRow> active = issues.stream()
                .filter(issue -> startOfLatest(issue) != null && !startOfLatest(issue).isBefore(activeSince))
                .map(issue -> new IssueRow(issue, isProductive(plan, issue.reached()),
                        plan.issuePages().get(DeploymentLogSlugs.keyOf(issue.key()))))
                .sorted(Comparator.comparing(IssueRow::productive)
                        .thenComparing(row -> startOfLatest(row.issue()), Comparator.reverseOrder())
                        .thenComparing(row -> row.issue().key(), DeploymentLogPages::compareIssueKeys))
                .toList();
        ProjectView view = new ProjectView(project, cut(active, properties.getChanges().getProjectMaxRows()));

        List<IssueView> views = new ArrayList<>();
        for (DeploymentLogJiraIssues.Issue issue : issues) {
            IssuePage page = plan.issuePages().get(DeploymentLogSlugs.keyOf(issue.key()));
            if (page != null) {
                views.add(new IssueView(page, issue, deploymentsOf(issue, plan.since())));
            }
        }
        return new ProjectPages(view, views);
    }

    /** The links of one deployment's details into the site, by the plan the details read API links by. */
    public DeploymentLogLinks linksOf(DeploymentLogDeployment deployment) {
        DeploymentLogSitePlan plan = recentPlan();
        Map<String, String> issues = new LinkedHashMap<>();
        content.entry(deployment.content()).map(DeploymentLogEntry::jiraKeys).orElse(List.of())
                .forEach(key -> plan.issuePath(key).ifPresent(path -> issues.putIfAbsent(key, path)));
        return new DeploymentLogLinks(plan.systemPath(deployment.system()).orElse(null),
                plan.componentPath(deployment.system(), deployment.component()).orElse(null), issues);
    }

    private PlannedSystem planned(DeploymentLogSystems.SystemEntry system, String slug,
                                  List<DeploymentLogActivity> activity) {
        Set<String> names = new LinkedHashSet<>();
        system.components().forEach(component -> names.add(component.name()));
        activity.forEach(entry -> names.add(entry.component()));
        Map<String, String> slugs = DeploymentLogSlugs.of(names);
        Set<String> deployed = new LinkedHashSet<>();
        Map<String, Long> history = new HashMap<>();
        for (DeploymentLogActivity entry : activity) {
            deployed.add(DeploymentLogSlugs.keyOf(entry.component()));
            history.merge(DeploymentLogSlugs.keyOf(entry.environment()), entry.deployments(), Long::sum);
        }
        slugs.keySet().retainAll(deployed);
        return new PlannedSystem(system.name(), slug, system, slugs, history);
    }

    /**
     * The issues that get a view: every issue whose latest deployment is within the time window, the most
     * recently active first, up to the maximum of views.
     */
    private Map<String, IssuePage> issuePages(List<PlannedProject> projects, Instant since) {
        record Candidate(PlannedProject project, String key, Instant latest) {
        }
        List<Candidate> candidates = new ArrayList<>();
        Map<String, Map<String, String>> issueSlugs = new HashMap<>();
        for (PlannedProject project : projects) {
            List<DeploymentLogJiraIssues.Issue> issues = read(DeploymentLogResourceKind.JIRA_ISSUES, project.key(),
                    content::jiraIssues).map(DeploymentLogJiraIssues::issues).orElse(List.of());
            issueSlugs.put(project.key(), DeploymentLogSlugs.of(issues.stream()
                    .map(DeploymentLogJiraIssues.Issue::key).toList()));
            for (DeploymentLogJiraIssues.Issue issue : issues) {
                Instant latest = startOfLatest(issue);
                if (latest != null && !latest.isBefore(since)) {
                    candidates.add(new Candidate(project, issue.key(), latest));
                }
            }
        }
        Map<String, IssuePage> pages = new HashMap<>();
        candidates.stream()
                .sorted(Comparator.comparing(Candidate::latest, Comparator.reverseOrder())
                        .thenComparing(Candidate::key, DeploymentLogPages::compareIssueKeys))
                .limit(properties.getIssues().getMaxPages())
                .forEach(candidate -> {
                    String key = DeploymentLogSlugs.keyOf(candidate.key());
                    String slug = issueSlugs.get(candidate.project().key()).get(key);
                    pages.putIfAbsent(key, new IssuePage(candidate.key(), candidate.project().key(),
                            candidate.project().slug(), slug));
                });
        return pages;
    }

    private Listing<DeploymentLogEntry> deploymentsOf(DeploymentLogJiraIssues.Issue issue, Instant since) {
        Map<String, Instant> started = deployments.startedAtOf(issue.deployments(), since);
        List<String> newest = started.entrySet().stream()
                .sorted(Map.Entry.<String, Instant>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder())))
                .limit(properties.getIssues().getMaxRows())
                .map(Map.Entry::getKey)
                .toList();
        return new Listing<>(entriesOf(deployments.findAll(newest)), started.size());
    }

    private List<VersionView> versionsOf(DeploymentLogVersionFlows.Component flow, Instant since) {
        int perVersion = properties.getFlow().getMaxDeploymentsPerVersion();
        return flow.versions().stream()
                .map(version -> {
                    List<DeploymentLogVersionFlows.Deployment> within = version.deployments().stream()
                            .filter(deployment -> deployment.startedAt() != null
                                                  && !deployment.startedAt().isBefore(since))
                            .sorted(Comparator.comparing(DeploymentLogVersionFlows.Deployment::startedAt,
                                    Comparator.reverseOrder()))
                            .toList();
                    return new VersionView(version.name(), version.latestDeploymentAt(), version.latency(),
                            version.jiraIssues(), cut(within, perVersion));
                })
                .filter(version -> version.deployments().total() > 0)
                .sorted(Comparator.comparing(VersionView::latestDeploymentAt,
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(VersionView::name))
                .toList();
    }

    /**
     * The cells of one row, a column per environment. A development environment is not compared, so its cell has
     * no drift whatever the docs API delivered for it.
     */
    private static List<Cell> cellsOf(DeploymentLogCurrentState.Component component, List<Environment> columns) {
        List<Cell> cells = new ArrayList<>();
        for (Environment column : columns) {
            cells.add(component.environments().stream()
                    .filter(cell -> cell.environment().equalsIgnoreCase(column.name()))
                    .findFirst()
                    .map(cell -> new Cell(cell.version(), cell.deployedAt(), cell.externalId(),
                            column.development() ? null : cell.drift()))
                    .orElse(null));
        }
        return cells;
    }

    private static Map<String, String> componentNames(PlannedSystem system) {
        Map<String, String> names = new HashMap<>();
        system.entry().components().forEach(component ->
                names.putIfAbsent(DeploymentLogSlugs.keyOf(component.name()), component.name()));
        return names;
    }

    private List<DeploymentLogEntry> entriesOf(Collection<DeploymentLogDeployment> stored) {
        List<DeploymentLogEntry> entries = new ArrayList<>();
        for (DeploymentLogDeployment deployment : stored) {
            content.entry(deployment.content()).ifPresent(entries::add);
        }
        entries.sort(NEWEST_FIRST);
        return entries;
    }

    private DeploymentLogEnvironments environments() {
        return read(DeploymentLogResourceKind.ENVIRONMENTS, null, content::environments)
                .orElseGet(DeploymentLogEnvironments::none);
    }

    private <T> Optional<T> read(DeploymentLogResourceKind kind, String key, Function<byte[], Optional<T>> parser) {
        return resources.find(kind, key).flatMap(resource -> parser.apply(resource.content()));
    }

    private static boolean isProductive(DeploymentLogSitePlan plan, String environment) {
        return environment != null && plan.environments().named(environment)
                .map(Environment::productive).orElse(false);
    }

    private static Instant startOfLatest(DeploymentLogJiraIssues.Issue issue) {
        return issue.latestDeployment() == null ? null : issue.latestDeployment().startedAt();
    }

    private static String projectKeyOf(List<String> keys, String folded) {
        return keys.stream().filter(key -> DeploymentLogSlugs.keyOf(key).equals(folded)).findFirst()
                .orElse(folded);
    }

    /** Issue keys by project and then by number, as people count them: {@code PROJ-9} before {@code PROJ-10}. */
    static int compareIssueKeys(String first, String second) {
        Matcher one = ISSUE_KEY.matcher(first.strip().toUpperCase(Locale.ROOT));
        Matcher other = ISSUE_KEY.matcher(second.strip().toUpperCase(Locale.ROOT));
        if (one.matches() && other.matches()) {
            int byProject = one.group(1).compareTo(other.group(1));
            if (byProject != 0) {
                return byProject;
            }
            int byNumber = new BigInteger(one.group(2)).compareTo(new BigInteger(other.group(2)));
            if (byNumber != 0) {
                return byNumber;
            }
        }
        return first.compareTo(second);
    }

    private <T> Listing<T> cut(List<T> entries, int maximum) {
        return new Listing<>(entries.size() > maximum ? entries.subList(0, maximum) : entries, entries.size());
    }

    private Instant back(Instant from, Period period) {
        return from.atZone(clock.getZone()).minus(period).toInstant();
    }
}
