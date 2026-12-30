package ch.admin.bit.jeap.doc.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/**
 * The build a part is served from, with the columns that serving reads, one row per part.
 * <p>
 * Only read through this mapping. {@link DocumentationPublishedPartJpaRepository} writes the rows with native
 * statements, in the transaction that records a build's success or removes a part.
 */
@Entity
@Immutable
@Table(name = "documentation_published_part")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for jpa
class DocumentationPublishedPartEntity {

    /** Unique like the primary key (site, part), and a single column, so the read-only mapping needs no id class. */
    @Id
    @Column(name = "build_id")
    private long buildId;

    @Column(nullable = false)
    private String site;

    @Column(nullable = false)
    private String part;

    @Column(name = "object_prefix")
    private String objectPrefix;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "content_digest")
    private String contentDigest;

    @Column(name = "page_count", nullable = false)
    private int pageCount;

    @Column(name = "size_in_bytes", nullable = false)
    private long sizeInBytes;
}
