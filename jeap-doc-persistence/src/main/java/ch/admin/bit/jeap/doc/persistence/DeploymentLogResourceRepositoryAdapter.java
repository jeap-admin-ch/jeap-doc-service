package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceRef;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * The resources of the Deployment Log Service's {@code /docs-api} stored as they arrived.
 */
@Component
@RequiredArgsConstructor
class DeploymentLogResourceRepositoryAdapter implements DeploymentLogResourceRepository {

    private final DeploymentLogResourceJpaRepository resources;

    @Override
    @Transactional(readOnly = true)
    public List<DeploymentLogResourceRef> findRefs(DeploymentLogResourceKind kind) {
        return resources.findByKindOrderByResourceKeyAsc(kind.name()).stream()
                .map(DeploymentLogResourceRepositoryAdapter::ref)
                .flatMap(Optional::stream)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DeploymentLogResourceRef> findRef(DeploymentLogResourceKind kind, String key) {
        return resources.findRef(kind.name(), key).flatMap(DeploymentLogResourceRepositoryAdapter::ref);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DeploymentLogResource> find(DeploymentLogResourceKind kind, String key) {
        return resources.findOne(kind.name(), key).flatMap(DeploymentLogResourceRepositoryAdapter::resource);
    }

    @Override
    @Transactional
    public void store(Collection<DeploymentLogResource> toStore) {
        toStore.forEach(this::storeOne);
    }

    @Override
    @Transactional
    public void replace(DeploymentLogResource index, Collection<DeploymentLogResourceRef> removed) {
        for (DeploymentLogResourceRef ref : removed) {
            resources.removeOne(ref.kind().name(), ref.key());
        }
        storeOne(index);
    }

    @Override
    @Transactional
    public void confirm(Collection<DeploymentLogResourceRef> refs, Instant checkedAt) {
        for (DeploymentLogResourceRef ref : refs) {
            resources.confirm(ref.kind().name(), ref.key(), checkedAt);
        }
    }

    private void storeOne(DeploymentLogResource resource) {
        DeploymentLogResourceEntity entity = resources.findOne(resource.kind().name(), resource.key())
                .orElseGet(DeploymentLogResourceEntity::new);
        entity.setKind(resource.kind().name());
        if (entity.getId() == null) {
            // The key is not updatable: a row found by its folded key keeps the spelling it was stored with.
            entity.setResourceKey(resource.key());
        }
        entity.setEtag(resource.etag());
        entity.setContent(resource.content());
        entity.setSizeInBytes(resource.sizeInBytes());
        entity.setImportedAt(resource.importedAt());
        entity.setCheckedAt(resource.importedAt());
        resources.save(entity);
    }

    private static Optional<DeploymentLogResourceRef> ref(DeploymentLogResourceRefView view) {
        return storedKind(view.getKind())
                .map(kind -> new DeploymentLogResourceRef(kind, view.getResourceKey(), view.getEtag()));
    }

    private static Optional<DeploymentLogResource> resource(DeploymentLogResourceEntity entity) {
        return storedKind(entity.getKind()).map(kind -> new DeploymentLogResource(kind, entity.getResourceKey(),
                entity.getEtag(), entity.getContent(), entity.getSizeInBytes(), entity.getImportedAt()));
    }

    private static Optional<DeploymentLogResourceKind> storedKind(String name) {
        try {
            return Optional.of(DeploymentLogResourceKind.valueOf(name));
        } catch (IllegalArgumentException unknownAfterRollback) {
            return Optional.empty();
        }
    }
}
