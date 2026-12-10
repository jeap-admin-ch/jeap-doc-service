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
 * One day deployments started on.
 */
@Entity
@Table(name = "deploymentlog_day")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for jpa
class DeploymentLogDayEntity implements Persistable<LocalDate> {

    @Id
    @Column(nullable = false, updatable = false)
    private LocalDate day;

    /** Null when the day is stale. */
    private String etag;

    @Column(name = "deployment_count", nullable = false)
    private int deploymentCount;

    @Column(name = "imported_at", nullable = false)
    private Instant importedAt;

    @Column(name = "checked_at", nullable = false)
    private Instant checkedAt;

    /** An assigned identifier would otherwise make every insert a {@code merge}, a select before it. */
    @Transient
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private boolean justCreated;

    static DeploymentLogDayEntity created(LocalDate day) {
        DeploymentLogDayEntity entity = new DeploymentLogDayEntity();
        entity.day = day;
        entity.justCreated = true;
        return entity;
    }

    @Override
    public LocalDate getId() {
        return day;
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
