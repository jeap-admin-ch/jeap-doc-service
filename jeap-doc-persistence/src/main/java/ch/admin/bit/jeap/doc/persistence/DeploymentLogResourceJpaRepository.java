package ch.admin.bit.jeap.doc.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The resources of the Deployment Log Service's {@code /docs-api} stored as they arrived.
 * <p>
 * Every query that addresses one resource folds the key the way the unique index does. They are written out
 * because Spring Data renders {@code IgnoreCase} as {@code upper(...)}, which the index on {@code lower(...)}
 * cannot serve.
 */
interface DeploymentLogResourceJpaRepository extends JpaRepository<DeploymentLogResourceEntity, Long> {

    List<DeploymentLogResourceRefView> findByKindOrderByResourceKeyAsc(String kind);

    @Query("""
            select r.kind as kind, r.resourceKey as resourceKey, r.etag as etag from DeploymentLogResourceEntity r
            where r.kind = :kind and lower(coalesce(r.resourceKey, '')) = lower(coalesce(:key, ''))""")
    Optional<DeploymentLogResourceRefView> findRef(@Param("kind") String kind, @Param("key") String key);

    @Query("""
            select r from DeploymentLogResourceEntity r
            where r.kind = :kind and lower(coalesce(r.resourceKey, '')) = lower(coalesce(:key, ''))""")
    Optional<DeploymentLogResourceEntity> findOne(@Param("kind") String kind, @Param("key") String key);

    @Modifying
    @Query("""
            update DeploymentLogResourceEntity r set r.checkedAt = :checkedAt
            where r.kind = :kind and lower(coalesce(r.resourceKey, '')) = lower(coalesce(:key, ''))""")
    int confirm(@Param("kind") String kind, @Param("key") String key, @Param("checkedAt") Instant checkedAt);

    /** One resource per statement: a key joined with another into one {@code in} could match a neighbour. */
    @Modifying
    @Query("""
            delete from DeploymentLogResourceEntity r
            where r.kind = :kind and lower(coalesce(r.resourceKey, '')) = lower(coalesce(:key, ''))""")
    int removeOne(@Param("kind") String kind, @Param("key") String key);
}
