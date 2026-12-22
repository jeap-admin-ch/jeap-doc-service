package ch.admin.bit.jeap.doc.persistence;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

interface DeploymentLogDeploymentJpaRepository extends JpaRepository<DeploymentLogDeploymentEntity, String> {

    @Query("select d.etag from DeploymentLogDeploymentEntity d where d.externalId = :externalId")
    Optional<String> findEtag(@Param("externalId") String externalId);

    /**
     * Clears a day for its replacement, and every deployment it is about to hold wherever it is stored now. The
     * identifiers are bound as one array, so the statement has two parameters however busy the day was.
     */
    @Modifying
    @Query(value = "delete from deploymentlog_deployment where day = :day or external_id = any(:externalIds)",
            nativeQuery = true)
    int clearForDay(@Param("day") LocalDate day, @Param("externalIds") String[] externalIds);

    /** The deployments per system, component and environment that started at or after the moment. */
    @Query("select d.systemName, d.component, d.environment, count(d) from DeploymentLogDeploymentEntity d "
           + "where d.startedAt >= :since group by d.systemName, d.component, d.environment")
    List<Object[]> countBySubjectSince(@Param("since") Instant since);

    /**
     * The system and the environment are matched ignoring case, as the page plan matches them: a deployment it
     * counts for an environment must be listed there too. Both are lowered on both sides, which is what the index
     * of the system holds.
     */
    @Query("select d from DeploymentLogDeploymentEntity d where lower(d.systemName) = lower(:system) "
           + "and lower(d.environment) = lower(:environment) and d.startedAt >= :since "
           + "order by d.startedAt desc, d.externalId desc")
    List<DeploymentLogDeploymentEntity> findLatestOfSystem(@Param("system") String system,
                                                           @Param("environment") String environment,
                                                           @Param("since") Instant since, Limit limit);

    /**
     * The latest deployments of each component of its system, ranked per pair. Both sides are lowered by the
     * database, which is what the index of the system and component holds. The pairs are bound as two arrays of the same
     * length, as in clearForDay, and unnested side by side; the caller passes each pair once.
     */
    @Query(value = "select d.* from deploymentlog_deployment d where d.external_id in ("
                   + "select ranked.external_id from (select deployment.external_id, row_number() over ("
                   + "partition by lower(deployment.system_name), lower(deployment.component) "
                   + "order by deployment.started_at desc, deployment.external_id desc) as position "
                   + "from deploymentlog_deployment deployment "
                   + "join unnest(:systems, :components) as wanted(system_name, component) "
                   + "on lower(deployment.component) = lower(wanted.component) "
                   + "and lower(deployment.system_name) = lower(wanted.system_name)) ranked "
                   + "where ranked.position <= :perComponent) "
                   + "order by d.started_at desc, d.external_id desc", nativeQuery = true)
    List<DeploymentLogDeploymentEntity> findLatestOfComponents(@Param("systems") String[] systems,
                                                               @Param("components") String[] components,
                                                               @Param("perComponent") int perComponent);

    /** The environment is matched ignoring case, as in findLatestOfSystem, and its index holds it lowered. */
    @Query("select d from DeploymentLogDeploymentEntity d where lower(d.environment) = lower(:environment) "
           + "and d.startedAt >= :since order by d.startedAt desc, d.externalId desc")
    List<DeploymentLogDeploymentEntity> findLatestOnEnvironment(@Param("environment") String environment,
                                                                @Param("since") Instant since, Limit limit);

    /** Counted as findLatestOnEnvironment lists, on the same index. */
    @Query("select count(d) from DeploymentLogDeploymentEntity d where lower(d.environment) = lower(:environment) "
           + "and d.startedAt >= :since")
    long countOnEnvironmentSince(@Param("environment") String environment, @Param("since") Instant since);

    /** The start of each of the deployments, without their content. Bound as one array, as in clearForDay. */
    @Query(value = "select external_id, started_at from deploymentlog_deployment "
                   + "where external_id = any(:externalIds) and started_at >= :since", nativeQuery = true)
    List<Object[]> findStartedAt(@Param("externalIds") String[] externalIds, @Param("since") Instant since);
}
