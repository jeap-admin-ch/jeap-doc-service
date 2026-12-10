package ch.admin.bit.jeap.doc.domain.port;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDayContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDayEntry;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceRef;

import java.time.LocalDate;
import java.util.List;

/**
 * The Deployment Log Service's {@code /docs-api}, as the deployment-log import reads it.
 * <p>
 * Every resource but the index of the days is read conditionally: the import sends the tag of what it holds,
 * and an unchanged resource costs a {@code 304}.
 */
public interface DeploymentLogUpstream {

    /** Whether a Deployment Log Service is configured for this instance at all. */
    boolean isConfigured();

    /**
     * One resource that is stored as it arrives.
     *
     * @param key       the system name or project key, null for a kind that is not keyed
     * @param knownEtag the tag of the stored copy, null to ask unconditionally
     * @throws DeploymentLogUnavailableException when the Deployment Log Service could not be read
     */
    Fetch<DeploymentLogResource> resource(DeploymentLogResourceKind kind, String key, String knownEtag);

    /**
     * The resources an index lists, with the tag of each.
     *
     * @param index a stored {@link DeploymentLogResourceKind#SYSTEMS_INDEX} or {@code JIRA_PROJECTS_INDEX}
     * @throws DeploymentLogUnavailableException when the index cannot be read, or lists an entry without an
     *                                           identity or a tag - an entry left out would read as withdrawn
     */
    List<DeploymentLogResourceRef> entriesOf(DeploymentLogResource index);

    /**
     * The index of the days deployments started on.
     *
     * @param from the first day to list, null for every day
     * @throws DeploymentLogUnavailableException when the Deployment Log Service could not be read
     */
    List<DeploymentLogDayEntry> days(LocalDate from);

    /**
     * Every deployment of one day.
     *
     * @param knownEtag the tag of the stored day, null to ask unconditionally
     * @throws DeploymentLogUnavailableException when the Deployment Log Service could not be read
     */
    Fetch<DeploymentLogDayContent> day(LocalDate day, String knownEtag);

    /**
     * One deployment.
     *
     * @param knownEtag the tag of the stored deployment, null to ask unconditionally
     * @throws DeploymentLogUnavailableException when the Deployment Log Service could not be read
     */
    Fetch<DeploymentLogDeployment> deployment(String externalId, String knownEtag);

    /**
     * What one conditional read came back with. Four answers, because the import treats each differently.
     */
    sealed interface Fetch<T> {

        /** Content that is newer than what is stored, or that nothing was stored for. */
        record Stored<T>(T value) implements Fetch<T> {
        }

        /** "Not modified" against the tag of the stored copy: it is still current. */
        record Unchanged<T>() implements Fetch<T> {
        }

        /** {@code 404}: the Deployment Log Service does not have it. */
        record Gone<T>() implements Fetch<T> {
        }

        /** The answer could not be used - too large, a redirect, no tag. The reason has been logged. */
        record Skipped<T>(String reason) implements Fetch<T> {
        }

        static <T> Fetch<T> stored(T value) {
            return new Stored<>(value);
        }

        static <T> Fetch<T> unchanged() {
            return new Unchanged<>();
        }

        static <T> Fetch<T> gone() {
            return new Gone<>();
        }

        static <T> Fetch<T> skipped(String reason) {
            return new Skipped<>(reason);
        }
    }
}
