package ch.admin.bit.jeap.doc.sitegenerator;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogActivity;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogCurrentState;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDay;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDayContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEntry;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDetails;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEnvironments;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportOutcome;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportRun;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportState;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssues;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceRef;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSystems;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogVersionFlows;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What the deployment-log import stored, in memory and already parsed: the resources, the deployments and the
 * parser in one. A stored body is a token naming its parsed value - the parsing is the adapter's test.
 * <p>
 * Every change is stored as an import would store it, which records that it ended, so a plan held over it is
 * computed again.
 */
final class FakeDeploymentLog implements DeploymentLogResourceRepository, DeploymentLogResourceContent,
        DeploymentLogDeploymentRepository, DeploymentLogImportRepository {

    private static final Comparator<DeploymentLogDeployment> NEWEST_FIRST =
            Comparator.comparing(DeploymentLogDeployment::startedAt, Comparator.reverseOrder())
                    .thenComparing(DeploymentLogDeployment::externalId, Comparator.reverseOrder());

    private final Map<String, Object> parsed = new HashMap<>();
    private final Map<String, DeploymentLogResource> resources = new HashMap<>();
    private final Map<String, DeploymentLogDeployment> deployments = new LinkedHashMap<>();
    private int imports;

    FakeDeploymentLog environments(DeploymentLogEnvironments environments) {
        return resource(DeploymentLogResourceKind.ENVIRONMENTS, null, environments);
    }

    FakeDeploymentLog systems(DeploymentLogSystems systems) {
        return resource(DeploymentLogResourceKind.SYSTEMS_INDEX, null, systems);
    }

    FakeDeploymentLog currentState(DeploymentLogCurrentState state) {
        return resource(DeploymentLogResourceKind.CURRENT_STATE, state.system(), state);
    }

    FakeDeploymentLog versionFlows(DeploymentLogVersionFlows flows) {
        return resource(DeploymentLogResourceKind.VERSION_FLOWS, flows.system(), flows);
    }

    FakeDeploymentLog jiraProjects(String... keys) {
        return resource(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, null, List.of(keys));
    }

    FakeDeploymentLog jiraIssues(DeploymentLogJiraIssues issues) {
        return resource(DeploymentLogResourceKind.JIRA_ISSUES, issues.project(), issues);
    }

    FakeDeploymentLog deployments(DeploymentLogEntry... entries) {
        imports++;
        for (DeploymentLogEntry entry : entries) {
            String token = "entry:" + entry.externalId();
            parsed.put(token, entry);
            deployments.put(entry.externalId(), new DeploymentLogDeployment(entry.externalId(),
                    LocalDate.ofInstant(entry.startedAt(), ZoneOffset.UTC), "sha256:" + entry.externalId(),
                    entry.system(), entry.component(), entry.environment(), entry.startedAt(), bytes(token)));
        }
        return this;
    }

    private FakeDeploymentLog resource(DeploymentLogResourceKind kind, String key, Object value) {
        imports++;
        String token = kind + ":" + key;
        parsed.put(token, value);
        // The tag follows the value, as the docs API's follows the content: replaced content has a new tag.
        resources.put(identity(kind, key), new DeploymentLogResource(kind, key,
                "\"" + token + "#" + Objects.hashCode(value) + "\"", bytes(token),
                token.length(), Instant.EPOCH));
        return this;
    }

    // --- the imports ----------------------------------------------------------------------------------------

    @Override
    public DeploymentLogImportState state(DeploymentLogImportRun run) {
        DeploymentLogImportState none = DeploymentLogImportState.none(run);
        return run == DeploymentLogImportRun.HOURLY
                ? none.finished(0, Instant.EPOCH.plusSeconds(imports), DeploymentLogImportOutcome.CHANGED, true, null)
                : none;
    }

    @Override
    public void save(DeploymentLogImportState state) {
        throw new UnsupportedOperationException("the pages do not import");
    }

    // --- the stored resources --------------------------------------------------------------------------------

    @Override
    public Optional<DeploymentLogResource> find(DeploymentLogResourceKind kind, String key) {
        return Optional.ofNullable(resources.get(identity(kind, key)));
    }

    /** The stored resources of one kind, without their content: what tells which projects' issues changed. */
    @Override
    public List<DeploymentLogResourceRef> findRefs(DeploymentLogResourceKind kind) {
        return resources.values().stream()
                .filter(resource -> resource.kind() == kind)
                .map(resource -> new DeploymentLogResourceRef(kind, resource.key(), resource.etag()))
                .toList();
    }

    @Override
    public Optional<DeploymentLogResourceRef> findRef(DeploymentLogResourceKind kind, String key) {
        throw new UnsupportedOperationException("the pages do not list resources");
    }

    @Override
    public void store(Collection<DeploymentLogResource> stored) {
        throw new UnsupportedOperationException("the pages do not write");
    }

    @Override
    public void replace(DeploymentLogResource index, Collection<DeploymentLogResourceRef> removed) {
        throw new UnsupportedOperationException("the pages do not write");
    }

    @Override
    public void confirm(Collection<DeploymentLogResourceRef> confirmed, Instant checkedAt) {
        throw new UnsupportedOperationException("the pages do not write");
    }

    // --- the parser ------------------------------------------------------------------------------------------

    @Override
    public Optional<DeploymentLogEnvironments> environments(byte[] content) {
        return parsed(content, DeploymentLogEnvironments.class);
    }

    @Override
    public Optional<DeploymentLogSystems> systems(byte[] content) {
        return parsed(content, DeploymentLogSystems.class);
    }

    @Override
    public Optional<DeploymentLogCurrentState> currentState(byte[] content) {
        return parsed(content, DeploymentLogCurrentState.class);
    }

    @Override
    public Optional<DeploymentLogVersionFlows> versionFlows(byte[] content) {
        return parsed(content, DeploymentLogVersionFlows.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Optional<List<String>> jiraProjects(byte[] content) {
        return parsed(content, List.class).map(keys -> (List<String>) keys);
    }

    @Override
    public Optional<DeploymentLogJiraIssues> jiraIssues(byte[] content) {
        return parsed(content, DeploymentLogJiraIssues.class);
    }

    @Override
    public Optional<DeploymentLogEntry> entry(byte[] content) {
        return parsed(content, DeploymentLogEntry.class);
    }

    /** No page is written from the details; the details page reads them live. */
    @Override
    public Optional<DeploymentLogDetails.Deployment> details(byte[] content) {
        return parsed(content, DeploymentLogDetails.Deployment.class);
    }

    // --- the stored deployments ------------------------------------------------------------------------------

    @Override
    public List<DeploymentLogDay> days(LocalDate from) {
        throw new UnsupportedOperationException("the pages do not read days");
    }

    @Override
    public void replaceDay(DeploymentLogDayContent day, Instant importedAt) {
        throw new UnsupportedOperationException("the pages do not write");
    }

    @Override
    public void confirmDay(LocalDate day, Instant checkedAt) {
        throw new UnsupportedOperationException("the pages do not write");
    }

    @Override
    public void removeDays(Collection<LocalDate> days) {
        throw new UnsupportedOperationException("the pages do not write");
    }

    @Override
    public void markDayStale(LocalDate day) {
        throw new UnsupportedOperationException("the pages do not write");
    }

    @Override
    public Optional<String> etagOf(String externalId) {
        throw new UnsupportedOperationException("the pages do not read tags");
    }

    @Override
    public void store(DeploymentLogDeployment deployment, Instant importedAt) {
        throw new UnsupportedOperationException("the pages do not write");
    }

    @Override
    public Optional<DeploymentLogDeployment> find(String externalId) {
        return Optional.ofNullable(deployments.get(externalId));
    }

    @Override
    public long count() {
        return deployments.size();
    }

    @Override
    public List<DeploymentLogActivity> activitySince(Instant since) {
        Map<List<String>, Long> counts = new LinkedHashMap<>();
        startedSince(since).forEach(deployment -> counts.merge(
                List.of(deployment.system(), deployment.component(), deployment.environment()), 1L, Long::sum));
        List<DeploymentLogActivity> activity = new ArrayList<>();
        counts.forEach((subject, count) ->
                activity.add(new DeploymentLogActivity(subject.get(0), subject.get(1), subject.get(2), count)));
        return activity;
    }

    @Override
    public List<DeploymentLogDeployment> latestOfSystem(String system, String environment, Instant since,
                                                        int limit) {
        return startedSince(since)
                .filter(deployment -> deployment.system().toLowerCase(Locale.ROOT)
                        .equals(system.toLowerCase(Locale.ROOT)))
                .filter(deployment -> deployment.environment().equalsIgnoreCase(environment))
                .sorted(NEWEST_FIRST).limit(limit).toList();
    }

    @Override
    public List<DeploymentLogDeployment> latestOfComponents(
            Collection<DeploymentLogDeploymentRepository.ComponentOfSystem> components, int perComponent) {
        Set<List<String>> keys = components.stream().map(pair -> keyOf(pair.system(), pair.component()))
                .collect(Collectors.toSet());
        Map<List<String>, Integer> listed = new HashMap<>();
        return deployments.values().stream()
                .filter(deployment -> keys.contains(keyOf(deployment.system(), deployment.component())))
                .sorted(NEWEST_FIRST)
                .filter(deployment -> listed.merge(keyOf(deployment.system(), deployment.component()), 1,
                        Integer::sum) <= perComponent)
                .toList();
    }

    private static List<String> keyOf(String system, String component) {
        return List.of(system.toLowerCase(Locale.ROOT), component.toLowerCase(Locale.ROOT));
    }

    @Override
    public List<DeploymentLogDeployment> latestOnEnvironment(String environment, Instant since, int limit) {
        return startedSince(since).filter(deployment -> deployment.environment().equalsIgnoreCase(environment))
                .sorted(NEWEST_FIRST).limit(limit).toList();
    }

    @Override
    public long countOnEnvironment(String environment, Instant since) {
        return startedSince(since).filter(deployment -> deployment.environment().equalsIgnoreCase(environment)).count();
    }

    @Override
    public Map<String, Instant> startedAtOf(Collection<String> externalIds, Instant since) {
        Map<String, Instant> started = new HashMap<>();
        externalIds.stream().map(deployments::get).filter(Objects::nonNull)
                .filter(deployment -> !deployment.startedAt().isBefore(since))
                .forEach(deployment -> started.put(deployment.externalId(), deployment.startedAt()));
        return started;
    }

    @Override
    public List<DeploymentLogDeployment> findAll(Collection<String> externalIds) {
        return externalIds.stream().distinct().map(deployments::get).filter(Objects::nonNull).toList();
    }

    private Stream<DeploymentLogDeployment> startedSince(Instant since) {
        return deployments.values().stream().filter(deployment -> !deployment.startedAt().isBefore(since));
    }

    private <T> Optional<T> parsed(byte[] content, Class<T> type) {
        Object value = parsed.get(new String(content, StandardCharsets.UTF_8));
        return type.isInstance(value) ? Optional.of(type.cast(value)) : Optional.empty();
    }

    private static String identity(DeploymentLogResourceKind kind, String key) {
        return kind + ":" + (key == null ? "" : key.strip().toLowerCase(Locale.ROOT));
    }

    private static byte[] bytes(String token) {
        return token.getBytes(StandardCharsets.UTF_8);
    }
}
