package ch.admin.bit.jeap.doc.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * What the last deployment-log import of one run (SCOPED, HOURLY or FULL) did.
 */
@Entity
@Table(name = "deploymentlog_import")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for jpa
class DeploymentLogImportEntity {

    @Id
    @Column(nullable = false, updatable = false)
    private String run;

    @Column(name = "deployment_count", nullable = false)
    private long deploymentCount;

    @Column(name = "last_success_count")
    private Long lastSuccessCount;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(name = "last_success_at")
    private Instant lastSuccessAt;

    @Column(name = "last_complete_at")
    private Instant lastCompleteAt;

    /** A string rather than an enum mapping, so that a value a newer version wrote does not fail the row. */
    @Column(name = "last_outcome")
    private String lastOutcome;

    @Column(name = "failure_reason")
    private String failureReason;
}
