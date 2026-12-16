package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DocumentationBuildTrigger;
import ch.admin.bit.jeap.doc.domain.port.ExclusiveWork;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Runs a deployment-log import under its lock, and asks for the parts of the sites it publishes afterwards: the
 * parts of what the webhook calls named after a scoped run, and every part after an hourly or a full one.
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

    /**
     * Asks for the shell and the parts of what the scope names, once something was stored.
     *
     * @return whether this instance ran the import, false when another instance held the lock
     */
    public boolean importScoped(DeploymentLogImportScope scope) {
        return run(() -> deploymentLogImport.scoped(scope),
                () -> buildTrigger.requestBecauseTheDeploymentLogWasImported(scope));
    }

    /**
     * Asks for every part: the lists are counted back from now, so they move whatever was imported.
     *
     * @return whether this instance ran the import, false when another instance held the lock
     */
    public boolean importHourly() {
        return run(deploymentLogImport::hourly, buildTrigger::requestBecauseTheDeploymentLogWasReconciled);
    }

    /**
     * Asks for every part, as the hourly import does.
     *
     * @return whether this instance ran the import, false when another instance held the lock
     */
    public boolean importFull() {
        return run(deploymentLogImport::full, buildTrigger::requestBecauseTheDeploymentLogWasReconciled);
    }

    /**
     * @param askForTheParts asks for the parts the run changed and answers how many. A scoped run's request carries
     *                       when the first webhook call behind it was received, which the build records the
     *                       webhook-to-publication metric from once it is published
     */
    private boolean run(Supplier<Boolean> work, IntSupplier askForTheParts) {
        Optional<Boolean> askForBuild = exclusiveWork.underLock(LOCK, LEASE, work);
        if (askForBuild.isEmpty()) {
            log.debug("Another instance is importing the deployment log.");
            return false;
        }
        if (askForBuild.get()) {
            askForTheDocumentation(askForTheParts);
        }
        return true;
    }

    private void askForTheDocumentation(IntSupplier askForTheParts) {
        try {
            int parts = askForTheParts.getAsInt();
            if (parts > 0) {
                log.info("The deployment-log import asked for {} part(s) of the documentation to be built.", parts);
            }
        } catch (RuntimeException e) {
            log.warn("The deployment log was imported, but the documentation it changes could not be asked for. "
                     + "The next hourly import asks again.", e);
        }
    }
}
