package ch.admin.bit.jeap.doc.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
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
}
