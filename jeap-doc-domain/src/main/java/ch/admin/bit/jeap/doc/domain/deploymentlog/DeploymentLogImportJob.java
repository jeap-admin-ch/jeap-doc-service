package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DocumentationBuildTrigger;
import ch.admin.bit.jeap.doc.domain.port.ExclusiveWork;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Runs a deployment-log import under its lock, and asks for the sites it publishes afterwards.
 * <p>
 * One lock for all three runs: two of them at once would write the same rows. Of several instances, one runs
 * and the others find the lock taken - see {@link DeploymentLogImportPickup} for what each run does then.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeploymentLogImportJob {

    static final String LOCK = "deploymentLogImport";

    /**
     * How long the lock survives an instance that dies holding it. The lock is kept alive while it is held, so a
     * full run that takes longer keeps it.
     */
    private static final Duration LEASE = Duration.ofMinutes(5);

    private final DeploymentLogImport deploymentLogImport;
    private final ExclusiveWork exclusiveWork;
    private final DocumentationBuildTrigger buildTrigger;

    /** @return whether this instance ran the import, false when another instance held the lock */
    public boolean importScoped(DeploymentLogImportScope scope) {
        return run(() -> deploymentLogImport.scoped(scope), scope.notifiedAt());
    }

    /** @return whether this instance ran the import, false when another instance held the lock */
    public boolean importHourly() {
        return run(deploymentLogImport::hourly, null);
    }

    /** @return whether this instance ran the import, false when another instance held the lock */
    public boolean importFull() {
        return run(deploymentLogImport::full, null);
    }

    /**
     * @param notifiedAt when the first webhook call behind this run was received, null for a scheduled or an
     *                   operator's run. It goes with the build it asks for, which records the
     *                   webhook-to-publication metric once it is published
     */
    private boolean run(Supplier<Boolean> work, Instant notifiedAt) {
        Optional<Boolean> askForBuild = exclusiveWork.underLock(LOCK, LEASE, work);
        if (askForBuild.isEmpty()) {
            log.debug("Another instance is importing the deployment log.");
            return false;
        }
        if (askForBuild.get()) {
            askForTheDocumentation(notifiedAt);
        }
        return true;
    }

    private void askForTheDocumentation(Instant notifiedAt) {
        try {
            int parts = buildTrigger.requestBecauseTheDeploymentLogWasImported(notifiedAt);
            if (parts > 0) {
                log.info("The deployment-log import asked for {} part(s) of the documentation to be built.", parts);
            }
        } catch (RuntimeException e) {
            log.warn("The deployment log was imported, but the documentation it changes could not be asked for. "
                     + "The next hourly import asks again.", e);
        }
    }
}
