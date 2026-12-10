package ch.admin.bit.jeap.doc.domain.port;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceRef;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Where the resources of the Deployment Log Service's {@code /docs-api} that are stored as they arrive are kept:
 * the environments, the two indexes, and the current state, version flows and Jira issues they list.
 */
public interface DeploymentLogResourceRepository {

    /** Every stored resource of one kind, without its content. */
    List<DeploymentLogResourceRef> findRefs(DeploymentLogResourceKind kind);

    /** One stored resource without its content, by its key - null for a kind that is not keyed. */
    Optional<DeploymentLogResourceRef> findRef(DeploymentLogResourceKind kind, String key);

    /** One stored resource, by its key - null for a kind that is not keyed. */
    Optional<DeploymentLogResource> find(DeploymentLogResourceKind kind, String key);

    /** Stores the resources, each replacing what is stored under its kind and key. */
    void store(Collection<DeploymentLogResource> resources);

    /** Stores the completed index and removes withdrawn resources in the same transaction. */
    void replace(DeploymentLogResource index, Collection<DeploymentLogResourceRef> removed);

    /** Records that the stored copies are still the current ones, without rewriting their content. */
    void confirm(Collection<DeploymentLogResourceRef> resources, Instant checkedAt);
}
