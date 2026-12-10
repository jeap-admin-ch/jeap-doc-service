package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * What webhook calls named, merged: the deployments to read, the systems whose version flows and current state
 * to read, and the Jira projects whose issues to read.
 * <p>
 * Calls that arrive while an import is pending are merged into one scope, so the import reads the union of what
 * they named once. Systems and projects are compared ignoring case, as the Deployment Log Service matches them.
 * Immutable: merging gives a new scope.
 * <p>
 * <b>A scope also says when the first of its calls was received</b>, which is where the webhook-to-publication
 * metric starts. It is not part of what the scope names: two scopes naming the same things are equal whenever
 * their calls arrived.
 */
public final class DeploymentLogImportScope {

    private static final DeploymentLogImportScope EMPTY = new DeploymentLogImportScope(Map.of(), Set.of(),
            Set.of(), Set.of(), null);

    private final Map<String, DeploymentNotice> deployments;
    private final Set<String> versionFlowSystems;
    private final Set<String> currentStateSystems;
    private final Set<String> jiraProjects;
    private final Instant notifiedAt;

    private DeploymentLogImportScope(Map<String, DeploymentNotice> deployments, Set<String> versionFlowSystems,
                                     Set<String> currentStateSystems, Set<String> jiraProjects,
                                     Instant notifiedAt) {
        this.notifiedAt = notifiedAt;
        this.deployments = Collections.unmodifiableMap(new LinkedHashMap<>(deployments));
        this.versionFlowSystems = Collections.unmodifiableSet(folded(versionFlowSystems));
        this.currentStateSystems = Collections.unmodifiableSet(folded(currentStateSystems));
        this.jiraProjects = Collections.unmodifiableSet(folded(jiraProjects));
    }

    public static DeploymentLogImportScope empty() {
        return EMPTY;
    }

    public static DeploymentLogImportScope of(DeploymentNotice deployment, String system,
                                              boolean currentStateChanged, Set<String> jiraProjects) {
        return new DeploymentLogImportScope(Map.of(deployment.externalId(), deployment), Set.of(system),
                currentStateChanged ? Set.of(system) : Set.of(), jiraProjects, null);
    }

    /** This scope, as received by a webhook call at the given instant. */
    public DeploymentLogImportScope notifiedAt(Instant receivedAt) {
        return new DeploymentLogImportScope(deployments, versionFlowSystems, currentStateSystems, jiraProjects,
                receivedAt);
    }

    /** When the first webhook call merged into this scope was received; null where that is not known. */
    public Instant notifiedAt() {
        return notifiedAt;
    }

    /**
     * Both scopes in one. Where both name the same deployment, the other one's entity tag wins: calls are merged
     * in the order they arrive, so it is the later one. The merged scope was notified when the earlier of the
     * two was.
     */
    public DeploymentLogImportScope merge(DeploymentLogImportScope other) {
        if (other.isEmpty()) {
            return this;
        }
        if (isEmpty()) {
            return other;
        }
        Map<String, DeploymentNotice> mergedDeployments = new LinkedHashMap<>(deployments);
        mergedDeployments.putAll(other.deployments);
        return new DeploymentLogImportScope(mergedDeployments, union(versionFlowSystems, other.versionFlowSystems),
                union(currentStateSystems, other.currentStateSystems), union(jiraProjects, other.jiraProjects),
                earlier(notifiedAt, other.notifiedAt));
    }

    private static Instant earlier(Instant one, Instant other) {
        if (one == null) {
            return other;
        }
        return other == null || one.isBefore(other) ? one : other;
    }

    public boolean isEmpty() {
        return deployments.isEmpty() && versionFlowSystems.isEmpty() && currentStateSystems.isEmpty()
               && jiraProjects.isEmpty();
    }

    public Iterable<DeploymentNotice> deployments() {
        return deployments.values();
    }

    public Set<String> versionFlowSystems() {
        return versionFlowSystems;
    }

    public Set<String> currentStateSystems() {
        return currentStateSystems;
    }

    public Set<String> jiraProjects() {
        return jiraProjects;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DeploymentLogImportScope scope && deployments.equals(scope.deployments)
               && versionFlowSystems.equals(scope.versionFlowSystems)
               && currentStateSystems.equals(scope.currentStateSystems) && jiraProjects.equals(scope.jiraProjects);
    }

    @Override
    public int hashCode() {
        return deployments.hashCode();
    }

    @Override
    public String toString() {
        return "%d deployment(s), the version flows of %s, the current state of %s, the Jira issues of %s"
                .formatted(deployments.size(), versionFlowSystems, currentStateSystems, jiraProjects);
    }

    private static Set<String> union(Set<String> one, Set<String> other) {
        Set<String> union = folded(one);
        union.addAll(other);
        return union;
    }

    private static Set<String> folded(Set<String> values) {
        Set<String> folded = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        folded.addAll(values);
        return folded;
    }

    /**
     * One deployment a webhook call named.
     *
     * @param etag the tag the call named, quoted or not; null if it named none
     * @param day  the day its start falls on, whose stored tag the import marks stale
     */
    public record DeploymentNotice(String externalId, String etag, LocalDate day) {
    }
}
