package ch.admin.bit.jeap.doc.web.api.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportState;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

/**
 * Whether a Deployment Log Service is configured, and what each of its import runs last did.
 *
 * @param configured whether this instance reads a Deployment Log Service at all
 * @param imports    one entry per run: scoped, hourly and full
 */
@Schema(description = "The deployment-log imports of this instance")
record DeploymentLogImportsDto(boolean configured, List<ImportStateDto> imports) {

    /**
     * What the last run of one kind did, in the shape the architecture import reports it.
     *
     * @param run             {@code SCOPED}, {@code HOURLY} or {@code FULL}
     * @param deploymentCount how many deployments were stored when the run ended
     * @param lastOutcome     what the last run did, null while none ever has
     * @param failureReason   why the last run did not succeed, null if it did
     */
    @Schema(description = "What the last deployment-log import of one run did")
    record ImportStateDto(String run, long deploymentCount, Instant lastAttemptAt, Instant lastSuccessAt,
                          String lastOutcome, String failureReason) {

        static ImportStateDto of(DeploymentLogImportState state) {
            return new ImportStateDto(state.run().name(), state.deploymentCount(), state.lastAttemptAt(),
                    state.lastSuccessAt(), state.lastOutcome() == null ? null : state.lastOutcome().name(),
                    state.failureReason());
        }
    }
}
