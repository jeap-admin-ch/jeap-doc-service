package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDay;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDayContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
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
        return deployments.findById(externalId).map(entity -> new DeploymentLogDeployment(entity.getExternalId(),
                entity.getDay(), entity.getEtag(), entity.getSystemName(), entity.getComponent(),
                entity.getEnvironment(), entity.getStartedAt(), entity.getContent()));
    }

    @Override
    @Transactional(readOnly = true)
    public long count() {
        return deployments.count();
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
