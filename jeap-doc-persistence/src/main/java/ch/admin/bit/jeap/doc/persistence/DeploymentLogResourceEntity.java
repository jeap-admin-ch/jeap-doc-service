package ch.admin.bit.jeap.doc.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * One resource of the Deployment Log Service's {@code /docs-api}, stored as it arrived.
 */
@Entity
@Table(name = "deploymentlog_resource")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for jpa
class DeploymentLogResourceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "deploymentlog_resource_seq")
    @SequenceGenerator(name = "deploymentlog_resource_seq", sequenceName = "deploymentlog_resource_id_seq",
            allocationSize = 1)
    private Long id;

    @Column(nullable = false, updatable = false)
    private String kind;

    @Column(name = "resource_key", updatable = false)
    private String resourceKey;

    @Column(nullable = false)
    private String etag;

    @Column(nullable = false)
    private byte[] content;

    @Column(name = "size_in_bytes", nullable = false)
    private long sizeInBytes;

    @Column(name = "imported_at", nullable = false)
    private Instant importedAt;

    @Column(name = "checked_at", nullable = false)
    private Instant checkedAt;
}
