package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogActivity;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDay;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDayContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository.ComponentOfSystem;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The deployments read from the Deployment Log Service, with the days they were read by.
 * <p>
 * <b>A day is its own transaction.</b> The full import writes hundreds of thousands of deployments, and one
 * transaction over all of them would hold a snapshot and every row lock for as long as the import runs.
 */
@Component
@RequiredArgsConstructor
class DeploymentLogDeploymentRepositoryAdapter implements DeploymentLogDeploymentRepository {

    private static final int BATCH_SIZE = 1_000;

    private final DeploymentLogDayJpaRepository days;
    private final DeploymentLogDeploymentJpaRepository deployments;

    @Override
    @Transactional(readOnly = true)
    public List<DeploymentLogDay> days(LocalDate from) {
        List<DeploymentLogDayEntity> stored = from == null
                ? days.findAllByOrderByDayAsc()
                : days.findByDayGreaterThanEqualOrderByDayAsc(from);
        return stored.stream()
                .map(day -> new DeploymentLogDay(day.getDay(), day.getEtag(), day.getDeploymentCount()))
                .toList();
    }

    @Override
    @Transactional
    public void replaceDay(DeploymentLogDayContent content, Instant importedAt) {
        DeploymentLogDayEntity day = days.findById(content.day())
                .orElseGet(() -> DeploymentLogDayEntity.created(content.day()));
        day.setEtag(content.etag());
        day.setDeploymentCount(content.deployments().size());
        day.setImportedAt(importedAt);
        day.setCheckedAt(importedAt);
        days.save(day);
        // The day row first: the deployments refer to it.
        days.flush();
        deployments.clearForDay(content.day(),
                content.deployments().stream().map(DeploymentLogDeployment::externalId).toArray(String[]::new));
        deployments.saveAll(content.deployments().stream()
                .map(deployment -> entityOf(DeploymentLogDeploymentEntity.created(deployment.externalId()),
                        deployment, importedAt))
                .toList());
    }

    @Override
    @Transactional
    public void confirmDay(LocalDate day, Instant checkedAt) {
        days.confirm(day, checkedAt);
    }

    @Override
    @Transactional
    public void removeDays(Collection<LocalDate> toRemove) {
        toRemove.forEach(days::removeOne);
    }

    @Override
    @Transactional
    public void markDayStale(LocalDate day) {
        days.markStale(day);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> etagOf(String externalId) {
        return deployments.findEtag(externalId);
    }

    /**
     * Stores one deployment a webhook call named. A day that is not stored yet is created stale, so that the
     * next hourly run reads it whole.
     */
    @Override
    @Transactional
    public void store(DeploymentLogDeployment deployment, Instant importedAt) {
        if (!days.existsById(deployment.day())) {
            DeploymentLogDayEntity day = DeploymentLogDayEntity.created(deployment.day());
            day.setImportedAt(importedAt);
            day.setCheckedAt(importedAt);
            days.saveAndFlush(day);
        }
        Optional<DeploymentLogDeploymentEntity> stored = deployments.findById(deployment.externalId());
        LocalDate movedFrom = stored.map(DeploymentLogDeploymentEntity::getDay)
                .filter(day -> !day.equals(deployment.day()))
                .orElse(null);
        DeploymentLogDeploymentEntity entity = stored
                .orElseGet(() -> DeploymentLogDeploymentEntity.created(deployment.externalId()));
        deployments.saveAndFlush(entityOf(entity, deployment, importedAt));
        days.recount(deployment.day());
        if (movedFrom != null) {
            days.recount(movedFrom);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DeploymentLogDeployment> find(String externalId) {
        return deployments.findById(externalId).map(DeploymentLogDeploymentRepositoryAdapter::domainOf);
    }

    @Override
    @Transactional(readOnly = true)
    public long count() {
        return deployments.count();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeploymentLogActivity> activitySince(Instant since) {
        return deployments.countBySubjectSince(since).stream()
                .map(row -> new DeploymentLogActivity((String) row[0], (String) row[1], (String) row[2],
                        ((Number) row[3]).longValue()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeploymentLogDeployment> latestOfSystem(String system, String environment, Instant since,
                                                        int limit) {
        return deployments.findLatestOfSystem(system, environment, since, Limit.of(limit)).stream()
                .map(DeploymentLogDeploymentRepositoryAdapter::domainOf)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeploymentLogDeployment> latestOfComponents(Collection<ComponentOfSystem> components,
                                                            int perComponent) {
        // Each pair once, as the database folds it: a pair twice would join, and rank, every deployment twice.
        Map<List<String>, ComponentOfSystem> pairs = new LinkedHashMap<>();
        for (ComponentOfSystem pair : components) {
            if (pair.system() != null && pair.component() != null) {
                pairs.putIfAbsent(List.of(pair.system().toLowerCase(Locale.ROOT),
                        pair.component().toLowerCase(Locale.ROOT)), pair);
            }
        }
        if (pairs.isEmpty() || perComponent < 1) {
            return List.of();
        }
        return deployments.findLatestOfComponents(
                        pairs.values().stream().map(ComponentOfSystem::system).toArray(String[]::new),
                        pairs.values().stream().map(ComponentOfSystem::component).toArray(String[]::new),
                        perComponent).stream()
                .map(DeploymentLogDeploymentRepositoryAdapter::domainOf)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeploymentLogDeployment> latestOnEnvironment(String environment, Instant since, int limit) {
        return deployments.findLatestOnEnvironment(environment, since, Limit.of(limit)).stream()
                .map(DeploymentLogDeploymentRepositoryAdapter::domainOf)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countOnEnvironment(String environment, Instant since) {
        return deployments.countOnEnvironmentSince(environment, since);
    }

    /** In batches, so that one statement never binds an array of every deployment of a year. */
    @Override
    @Transactional(readOnly = true)
    public Map<String, Instant> startedAtOf(Collection<String> externalIds, Instant since) {
        Map<String, Instant> startedAt = new HashMap<>();
        for (List<String> batch : batchesOf(externalIds)) {
            for (Object[] row : deployments.findStartedAt(batch.toArray(String[]::new), since)) {
                startedAt.put((String) row[0], instantOf(row[1]));
            }
        }
        return startedAt;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeploymentLogDeployment> findAll(Collection<String> externalIds) {
        List<DeploymentLogDeployment> found = new ArrayList<>();
        for (List<String> batch : batchesOf(externalIds)) {
            deployments.findAllById(batch).forEach(entity -> found.add(domainOf(entity)));
        }
        return found;
    }

    private static List<List<String>> batchesOf(Collection<String> externalIds) {
        List<String> distinct = new ArrayList<>(new LinkedHashSet<>(externalIds));
        List<List<String>> batches = new ArrayList<>();
        for (int start = 0; start < distinct.size(); start += BATCH_SIZE) {
            batches.add(distinct.subList(start, Math.min(distinct.size(), start + BATCH_SIZE)));
        }
        return batches;
    }

    /** A native query hands a timestamp with time zone back as the driver reads it. */
    private static Instant instantOf(Object value) {
        return switch (value) {
            case Instant instant -> instant;
            case OffsetDateTime offset -> offset.toInstant();
            case Timestamp timestamp -> timestamp.toInstant();
            default -> throw new IllegalStateException("A start time came back as " + value.getClass().getName());
        };
    }

    private static DeploymentLogDeployment domainOf(DeploymentLogDeploymentEntity entity) {
        return new DeploymentLogDeployment(entity.getExternalId(), entity.getDay(), entity.getEtag(),
                entity.getSystemName(), entity.getComponent(), entity.getEnvironment(), entity.getStartedAt(),
                entity.getContent());
    }

    private static DeploymentLogDeploymentEntity entityOf(DeploymentLogDeploymentEntity entity,
                                                          DeploymentLogDeployment deployment, Instant importedAt) {
        entity.setDay(deployment.day());
        entity.setEtag(deployment.etag());
        entity.setSystemName(deployment.system());
        entity.setComponent(deployment.component());
        entity.setEnvironment(deployment.environment());
        entity.setStartedAt(deployment.startedAt());
        entity.setContent(deployment.content());
        entity.setImportedAt(importedAt);
        return entity;
    }
}
