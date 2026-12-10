package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportOutcome;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportRun;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportState;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the deployment-log imports have done, per run.
 */
@Component
@RequiredArgsConstructor
class DeploymentLogImportRepositoryAdapter implements DeploymentLogImportRepository {

    private final DeploymentLogImportJpaRepository imports;

    @Override
    @Transactional(readOnly = true)
    public DeploymentLogImportState state(DeploymentLogImportRun run) {
        return imports.findById(run.name())
                .map(entity -> new DeploymentLogImportState(run, entity.getDeploymentCount(),
                        entity.getLastSuccessCount(), entity.getLastAttemptAt(), entity.getLastSuccessAt(),
                        entity.getLastCompleteAt(), outcomeOf(entity), entity.getFailureReason()))
                .orElseGet(() -> DeploymentLogImportState.none(run));
    }

    @Override
    @Transactional
    public void save(DeploymentLogImportState state) {
        DeploymentLogImportEntity entity = imports.findById(state.run().name())
                .orElseGet(DeploymentLogImportEntity::new);
        entity.setRun(state.run().name());
        entity.setDeploymentCount(state.deploymentCount());
        entity.setLastSuccessCount(state.lastSuccessCount());
        entity.setLastAttemptAt(state.lastAttemptAt());
        entity.setLastSuccessAt(state.lastSuccessAt());
        entity.setLastCompleteAt(state.lastCompleteAt());
        entity.setLastOutcome(state.lastOutcome() == null ? null : state.lastOutcome().name());
        entity.setFailureReason(state.failureReason());
        imports.save(entity);
    }

    /** Null where a newer version wrote an outcome this one does not know. */
    private static DeploymentLogImportOutcome outcomeOf(DeploymentLogImportEntity entity) {
        if (entity.getLastOutcome() == null) {
            return null;
        }
        try {
            return DeploymentLogImportOutcome.valueOf(entity.getLastOutcome());
        } catch (IllegalArgumentException unknownToThisVersion) {
            return null;
        }
    }
}
