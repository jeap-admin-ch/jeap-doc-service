package ch.admin.bit.jeap.doc.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * The components of the systems of one environment.
 */
interface ArchitectureComponentJpaRepository extends JpaRepository<ArchitectureComponentEntity, Long> {

    /**
     * The rows of this table belonging to the given parents, in their stored order.
     * <p>
     * <b>One array parameter, not one parameter per identifier.</b> A derived {@code …In} query binds every
     * element of the collection separately, so the parameter count of this statement was the row count of the
     * table above it - and PostgreSQL's protocol allows 65535 of them. A landscape that grew past that would
     * not have got slower, it would have failed every build from then on. As an array it is one parameter and
     * one query plan whatever the size of the landscape.
     */
    @Query(value = "select * from architecture_component where system_id = any(:systemIds) order by ordinal",
            nativeQuery = true)
    List<ArchitectureComponentEntity> findBySystemIdInOrderByOrdinal(@Param("systemIds") Long[] systemIds);

    /**
     * The name and the last sighting of each component of one system, and nothing else: a page asks for it every
     * time it is shown, so it must not load a landscape to answer.
     */
    @Query("""
            select c.name, c.lastSeen, c.lastSeenZone
            from ArchitectureComponentEntity c, ArchitectureSystemEntity s
            where c.systemId = s.id and s.environment = :environment and lower(s.name) = lower(:system)
            order by c.name""")
    List<Object[]> findSightings(@Param("environment") String environment, @Param("system") String system);
}
