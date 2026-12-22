package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The stored deployments, in memory, answering like the database version does. */
final class InMemoryDeployments implements DeploymentLogDeploymentRepository {

    /** The newest first, ties by identifier, as the database orders them. */
    private static final Comparator<DeploymentLogDeployment> NEWEST_FIRST =
            Comparator.comparing(DeploymentLogDeployment::startedAt, Comparator.reverseOrder())
                    .thenComparing(DeploymentLogDeployment::externalId, Comparator.reverseOrder());

    final Map<String, DeploymentLogDeployment> byId = new ConcurrentHashMap<>();
    final Map<LocalDate, DeploymentLogDay> days = new ConcurrentHashMap<>();
    final List<LocalDate> confirmed = Collections.synchronizedList(new ArrayList<>());

    /** How often the deployments were counted. */
    int countQueries;

    /** Stores the deployments as an import would. */
    InMemoryDeployments with(DeploymentLogDeployment... deployments) {
        for (DeploymentLogDeployment deployment : deployments) {
            store(deployment, Instant.EPOCH);
        }
        return this;
    }

    @Override
    public List<DeploymentLogDay> days(LocalDate from) {
        return days.values().stream().filter(day -> from == null || !day.day().isBefore(from)).toList();
    }

    @Override
    public void replaceDay(DeploymentLogDayContent day, Instant importedAt) {
        byId.values().removeIf(deployment -> deployment.day().equals(day.day()));
        day.deployments().forEach(deployment -> byId.put(deployment.externalId(), deployment));
        days.put(day.day(), new DeploymentLogDay(day.day(), day.etag(), day.deployments().size()));
    }

    @Override
    public void confirmDay(LocalDate day, Instant checkedAt) {
        confirmed.add(day);
    }

    @Override
    public void removeDays(Collection<LocalDate> removed) {
        removed.forEach(day -> {
            days.remove(day);
            byId.values().removeIf(deployment -> deployment.day().equals(day));
        });
    }

    @Override
    public void markDayStale(LocalDate day) {
        days.computeIfPresent(day, (ignored, stored) ->
                new DeploymentLogDay(day, null, stored.deploymentCount()));
    }

    @Override
    public Optional<String> etagOf(String externalId) {
        return Optional.ofNullable(byId.get(externalId)).map(DeploymentLogDeployment::etag);
    }

    @Override
    public void store(DeploymentLogDeployment deployment, Instant importedAt) {
        days.putIfAbsent(deployment.day(), new DeploymentLogDay(deployment.day(), null, 0));
        byId.put(deployment.externalId(), deployment);
    }

    @Override
    public Optional<DeploymentLogDeployment> find(String externalId) {
        return Optional.ofNullable(byId.get(externalId));
    }

    @Override
    public long count() {
        countQueries++;
        return byId.size();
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
        String key = system.toLowerCase(Locale.ROOT);
        return startedSince(since)
                .filter(deployment -> deployment.system().toLowerCase(Locale.ROOT).equals(key))
                .filter(deployment -> deployment.environment().equalsIgnoreCase(environment))
                .sorted(NEWEST_FIRST)
                .limit(limit)
                .toList();
    }

    @Override
    public List<DeploymentLogDeployment> latestOfComponents(
            Collection<DeploymentLogDeploymentRepository.ComponentOfSystem> components, int perComponent) {
        Set<List<String>> keys = components.stream().map(pair -> keyOf(pair.system(), pair.component()))
                .collect(Collectors.toSet());
        Map<List<String>, Integer> listed = new HashMap<>();
        return byId.values().stream()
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
        return startedSince(since)
                .filter(deployment -> deployment.environment().equalsIgnoreCase(environment))
                .sorted(NEWEST_FIRST)
                .limit(limit)
                .toList();
    }

    @Override
    public long countOnEnvironment(String environment, Instant since) {
        return startedSince(since).filter(deployment -> deployment.environment().equalsIgnoreCase(environment)).count();
    }

    @Override
    public Map<String, Instant> startedAtOf(Collection<String> externalIds, Instant since) {
        Map<String, Instant> startedAt = new HashMap<>();
        externalIds.stream().map(byId::get).filter(Objects::nonNull)
                .filter(deployment -> deployment.startedAt() != null && !deployment.startedAt().isBefore(since))
                .forEach(deployment -> startedAt.put(deployment.externalId(), deployment.startedAt()));
        return startedAt;
    }

    @Override
    public List<DeploymentLogDeployment> findAll(Collection<String> externalIds) {
        return externalIds.stream().distinct().map(byId::get).filter(Objects::nonNull).toList();
    }

    private Stream<DeploymentLogDeployment> startedSince(Instant since) {
        return byId.values().stream()
                .filter(deployment -> deployment.startedAt() != null && !deployment.startedAt().isBefore(since));
    }
}
