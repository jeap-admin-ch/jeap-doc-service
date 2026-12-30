package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.port.PublicationTotals;
import ch.admin.bit.jeap.doc.domain.port.PublishedPart;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The build each part is served from. Every read is a range of the primary key (site, part), so it costs one row
 * per part of the site, however long the build history is.
 */
interface DocumentationPublishedPartJpaRepository extends Repository<DocumentationPublishedPartEntity, Long> {

    /** The published columns, copied from the build row that a statement selects as {@code b}. */
    String INSERT_FROM_BUILD = """
            insert into documentation_published_part as p (site, part, build_id, object_prefix, finished_at,
                                                           content_digest, page_count, size_in_bytes)
            select b.site, b.part, b.id, b.object_prefix, b.finished_at, b.content_digest, b.page_count,
                   b.size_in_bytes
              from documentation_build b
            """;

    /** A part's publication only ever moves to a higher build id. */
    String ONLY_IF_NEWER = """
            on conflict (site, part) do update
               set build_id       = excluded.build_id,
                   object_prefix  = excluded.object_prefix,
                   finished_at    = excluded.finished_at,
                   content_digest = excluded.content_digest,
                   page_count     = excluded.page_count,
                   size_in_bytes  = excluded.size_in_bytes
             where p.build_id < excluded.build_id
            """;

    /** The publication of one part, by the primary key. */
    Optional<DocumentationPublishedPartEntity> findBySiteAndPart(String site, String part);

    /** What is published for every part of a site, as the projection that serving a request needs. */
    @Query("""
            select new ch.admin.bit.jeap.doc.domain.port.PublishedPart(
                       p.part, p.objectPrefix, p.finishedAt, p.contentDigest, p.pageCount)
              from DocumentationPublishedPartEntity p
             where p.site = :site
            """)
    List<PublishedPart> findPublishedParts(@Param("site") String site);

    /** What the published parts of a site add up to: how many there are, their pages and their size. */
    @Query("""
            select new ch.admin.bit.jeap.doc.domain.port.PublicationTotals(
                       cast(count(p) as integer), cast(coalesce(sum(p.pageCount), 0) as integer),
                       coalesce(sum(p.sizeInBytes), 0))
              from DocumentationPublishedPartEntity p
             where p.site = :site
            """)
    PublicationTotals findPublishedTotals(@Param("site") String site);

    /**
     * When the oldest published part of a site was published. It is what says whether a part has quietly
     * stopped being rebuilt, which the newest publication cannot.
     */
    @Query("select min(p.finishedAt) from DocumentationPublishedPartEntity p where p.site = :site")
    Optional<Instant> findOldestPublicationOf(@Param("site") String site);

    /**
     * Makes a succeeded build the publication of its part, unless the part already has a newer one.
     * <p>
     * In the transaction that records the success, after that update is flushed: the values are read from the
     * build row, so the copy cannot differ from it. The conflict on (site, part) locks the existing row, and a
     * concurrent insert of the first row waits on the unique index. The waiting statement then compares against
     * the committed row, so the build with the higher id is published in either commit order.
     *
     * @return 1 when the build is now the publication of its part, 0 when a newer build is
     */
    @Modifying
    @Query(value = INSERT_FROM_BUILD + """
             where b.id = :buildId
               and b.state = 'SUCCEEDED'
            """ + ONLY_IF_NEWER, nativeQuery = true)
    int publish(@Param("buildId") long buildId);

    /**
     * Takes back the publication of a build that is no longer succeeded: a success whose commit reached the
     * database although the caller saw it fail, and which was then recorded as failed or aborted. The objects of
     * such a build are deleted next, so the part must not go on naming it.
     *
     * @return 1 when the build was the publication of its part, 0 otherwise
     */
    @Modifying
    @Query(value = "delete from documentation_published_part where build_id = :buildId", nativeQuery = true)
    int withdraw(@Param("buildId") long buildId);

    /**
     * Publishes the newest succeeded build of a part, if it has one - what the part falls back to after
     * {@link #withdraw}. One descent of the index on (site, part, state, id) of the build table.
     */
    @Modifying
    @Query(value = INSERT_FROM_BUILD + """
             where b.id = (select newest.id
                             from documentation_build newest
                            where newest.site = :site
                              and newest.part = :part
                              and newest.state = 'SUCCEEDED'
                            order by newest.id desc
                            limit 1)
            """ + ONLY_IF_NEWER, nativeQuery = true)
    int publishNewestOf(@Param("site") String site, @Param("part") String part);

    /** Keeps the copied prefix in step with {@link DocumentationBuildJpaRepository#forgetObjectPrefix}. */
    @Modifying
    @Query(value = "update documentation_published_part set object_prefix = null where object_prefix = :objectPrefix",
            nativeQuery = true)
    int forgetObjectPrefix(@Param("objectPrefix") String objectPrefix);

    /**
     * Removes the publication of one part. After its builds, in the same transaction: the reference is checked at
     * commit, and this is the order a success locks the two rows in.
     */
    @Modifying
    @Query(value = "delete from documentation_published_part where site = :site and part = :part",
            nativeQuery = true)
    int deletePart(@Param("site") String site, @Param("part") String part);
}
