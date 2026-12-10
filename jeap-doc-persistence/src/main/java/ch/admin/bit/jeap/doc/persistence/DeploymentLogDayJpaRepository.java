package ch.admin.bit.jeap.doc.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

interface DeploymentLogDayJpaRepository extends JpaRepository<DeploymentLogDayEntity, LocalDate> {

    List<DeploymentLogDayEntity> findAllByOrderByDayAsc();

    List<DeploymentLogDayEntity> findByDayGreaterThanEqualOrderByDayAsc(LocalDate from);

    @Modifying
    @Query("update DeploymentLogDayEntity d set d.checkedAt = :checkedAt where d.day = :day")
    int confirm(@Param("day") LocalDate day, @Param("checkedAt") Instant checkedAt);

    @Modifying
    @Query("update DeploymentLogDayEntity d set d.etag = null where d.day = :day")
    int markStale(@Param("day") LocalDate day);

    /** The deployments of the day go with it, by the foreign key's cascade. */
    @Modifying
    @Query("delete from DeploymentLogDayEntity d where d.day = :day")
    int removeOne(@Param("day") LocalDate day);

    @Modifying
    @Query(value = """
            update deploymentlog_day set deployment_count =
                (select count(*) from deploymentlog_deployment d where d.day = :day)
            where day = :day""", nativeQuery = true)
    int recount(@Param("day") LocalDate day);
}
