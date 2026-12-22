package ch.admin.bit.jeap.doc.domain.port;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogActivity;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDay;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDayContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Where the deployments read from the Deployment Log Service are kept, with the days they were read by.
 * <p>
 * Nothing here deletes a deployment by age: a deployment goes when the Deployment Log Service no longer has it.
 */
public interface DeploymentLogDeploymentRepository {

    /**
     * The stored days, without their deployments.
     *
     * @param from the first day, null for every stored day
     */
    List<DeploymentLogDay> days(LocalDate from);

    /**
     * Replaces the deployments of the day whole and records the day's tag, in one transaction - so a deployment
     * the Deployment Log Service removed from the day disappears here too.
     */
    void replaceDay(DeploymentLogDayContent day, Instant importedAt);

    /** Records that the stored day is still current, without rewriting its deployments. */
    void confirmDay(LocalDate day, Instant checkedAt);

    /** Removes the days and every deployment of them. */
    void removeDays(Collection<LocalDate> days);

    /**
     * Forgets the stored tag of the day, so that the next hourly run reads it whatever the index says. Does
     * nothing for a day that is not stored: the next run reads that one anyway.
     */
    void markDayStale(LocalDate day);

    /** The tag of the stored deployment. */
    Optional<String> etagOf(String externalId);

    /** Stores one deployment, replacing what is stored under its external ID. */
    void store(DeploymentLogDeployment deployment, Instant importedAt);

    /** One stored deployment, by its external ID. */
    Optional<DeploymentLogDeployment> find(String externalId);

    /** How many deployments are stored. */
    long count();

    /**
     * How many deployments each component had on each environment, counting those that started at or after the
     * given moment. Only components with at least one are listed.
     */
    List<DeploymentLogActivity> activitySince(Instant since);

    /**
     * The latest deployments of one system on one environment, the newest first.
     *
     * @param system      the system's name, matched ignoring case
     * @param environment matched ignoring case, as the page plan matches it
     * @param since       the earliest start listed
     * @param limit       how many at most
     */
    List<DeploymentLogDeployment> latestOfSystem(String system, String environment, Instant since, int limit);

    /**
     * The latest deployments of each of the components, on every environment and of any age. A component is one
     * of its system: two systems may each have a component of the same name.
     *
     * @param components   the components with their systems, both matched ignoring case
     * @param perComponent how many at most of each component
     * @return the newest first, ties by identifier
     */
    List<DeploymentLogDeployment> latestOfComponents(Collection<ComponentOfSystem> components, int perComponent);

    /** A component of the deployment log, under the system it belongs to there. */
    record ComponentOfSystem(String system, String component) {
    }

    /** The latest deployments of every system on one environment, matched ignoring case, the newest first. */
    List<DeploymentLogDeployment> latestOnEnvironment(String environment, Instant since, int limit);

    /**
     * How many deployments started on one environment at or after the moment, the environment matched ignoring
     * case as in {@link #latestOnEnvironment}: what that list leaves out is the difference.
     */
    long countOnEnvironment(String environment, Instant since);

    /**
     * When the stored deployments of the given identifiers started, for those that started at or after the given
     * moment. An identifier that is not stored, or started earlier, is left out.
     */
    Map<String, Instant> startedAtOf(Collection<String> externalIds, Instant since);

    /** The stored deployments of the given identifiers, in no particular order. */
    List<DeploymentLogDeployment> findAll(Collection<String> externalIds);
}
