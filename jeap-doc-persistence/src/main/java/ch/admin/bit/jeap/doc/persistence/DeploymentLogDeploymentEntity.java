package ch.admin.bit.jeap.doc.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.time.LocalDate;

/**
 * One deployment or undeployment: its key columns, and its payload as it arrived.
 */
@Entity
@Table(name = "deploymentlog_deployment")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for jpa
class DeploymentLogDeploymentEntity implements Persistable<String> {

    @Id
    @Column(name = "external_id", nullable = false, updatable = false)
    private String externalId;

    @Column(nullable = false)
    private LocalDate day;

    @Column(nullable = false)
    private String etag;

    @Column(name = "system_name", nullable = false)
    private String systemName;

    @Column(nullable = false)
    private String component;

    @Column(nullable = false)
    private String environment;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(nullable = false)
    private byte[] content;

    @Column(name = "imported_at", nullable = false)
    private Instant importedAt;

    /** An assigned identifier would otherwise make every insert a {@code merge}, a select before it. */
    @Transient
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private boolean justCreated;

    static DeploymentLogDeploymentEntity created(String externalId) {
        DeploymentLogDeploymentEntity entity = new DeploymentLogDeploymentEntity();
        entity.externalId = externalId;
        entity.justCreated = true;
        return entity;
    }

    @Override
    public String getId() {
        return externalId;
    }

    @Override
    public boolean isNew() {
        return justCreated;
    }

    @PostLoad
    @PostPersist
    void stored() {
        justCreated = false;
    }
}
