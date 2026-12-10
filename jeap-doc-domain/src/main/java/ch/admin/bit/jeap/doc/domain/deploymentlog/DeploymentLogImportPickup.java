package ch.admin.bit.jeap.doc.domain.deploymentlog;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * Runs the deployment-log imports of this instance, on one thread: the scoped one the webhook asks for, and the
 * hourly and full ones the schedules ask for.
 * <p>
 * The same shape as {@code GovernanceImportPickup}, with one difference: <b>a webhook call names what changed</b>,
 * so what is pending is a scope rather than a flag. Calls that arrive while an import is pending or running are
 * merged into one scope, which the next run reads once.
 * <p>
 * Imports requested by a webhook or operator retry after 30 seconds if another instance holds the lock.
 * Scheduled imports skip a busy lock because every instance's schedule fires at once. If a job throws,
 * the pickup retries the failed work after the same delay.
 */
@Slf4j
@Component
public class DeploymentLogImportPickup implements SmartLifecycle {

    private static final Duration RETRY_DELAY = Duration.ofSeconds(30);

    private final DeploymentLogImportJob job;
    private final Duration retryDelay;

    private final ScheduledThreadPoolExecutor imports = newExecutor();

    /** Guards the pending work. */
    private final Object pendingLock = new Object();
    private DeploymentLogImportScope pendingScope = DeploymentLogImportScope.empty();
    private boolean hourlyAsked;
    private boolean fullScheduled;
    private boolean fullRequested;

    /** Whether a run is already waiting to start, which is what makes a burst of asks one run. */
    private final AtomicBoolean queued = new AtomicBoolean();

    /** Whether a retry is already waiting, so that several calls wait for one retry and not one each. */
    private final AtomicBoolean retryPending = new AtomicBoolean();

    private volatile boolean running;

    private volatile boolean stopped;

    @Autowired
    public DeploymentLogImportPickup(DeploymentLogImportJob job) {
        this(job, RETRY_DELAY);
    }

    DeploymentLogImportPickup(DeploymentLogImportJob job, Duration retryDelay) {
        this.job = job;
        this.retryDelay = retryDelay;
    }

    /** The hourly schedule. */
    void pollHourly() {
        synchronized (pendingLock) {
            hourlyAsked = true;
        }
        request();
    }

    /** The nightly schedule. */
    void pollFull() {
        synchronized (pendingLock) {
            fullScheduled = true;
        }
        request();
    }

    /**
     * An operator asked for everything to be reconciled now. Returns immediately.
     *
     * @return whether the import will run - false once this instance is stopping
     */
    public boolean whenAskedForAFullImport() {
        return askForImport(Optional.empty());
    }

    /**
     * Asks for what a webhook call named to be read. Returns immediately - the caller answers {@code 202} before
     * the import has started.
     * <p>
     * A call before this starts is kept and read once it starts; a call after it stopped cannot be read here.
     *
     * @param scope what the call named, empty for a call that cannot be mapped - which asks for a full import
     * @return whether the import will run - false only once this instance is stopping
     */
    public boolean whenNotifiedByWebhook(Optional<DeploymentLogImportScope> scope) {
        return askForImport(scope);
    }

    private boolean askForImport(Optional<DeploymentLogImportScope> scope) {
        if (stopped) {
            return false;
        }
        synchronized (pendingLock) {
            if (scope.isPresent()) {
                pendingScope = pendingScope.merge(scope.get());
            } else {
                fullRequested = true;
            }
        }
        return !running || request();
    }

    private boolean request() {
        if (!running) {
            return false;
        }
        if (retryPending.get()) {
            return true;
        }
        if (!queued.compareAndSet(false, true)) {
            // One is already waiting, and it reads everything pending when it starts.
            return true;
        }
        try {
            imports.execute(this::runOnce);
            return true;
        } catch (RejectedExecutionException e) {
            queued.set(false);
            log.debug("This instance is stopping and starts no further deployment-log import.");
            return false;
        }
    }

    /**
     * Takes everything pending before the run rather than after it, so that a call arriving while the run reads
     * queues the next one. The scoped part runs first: it is what a reader is waiting for.
     */
    private void runOnce() {
        queued.set(false);
        // A request may already have queued this run before the preceding one needed a retry.
        if (retryPending.get()) {
            return;
        }
        DeploymentLogImportScope scope;
        boolean hourly;
        boolean full;
        boolean retryFull;
        synchronized (pendingLock) {
            scope = pendingScope;
            hourly = hourlyAsked;
            retryFull = fullRequested;
            full = fullScheduled || retryFull;
            pendingScope = DeploymentLogImportScope.empty();
            hourlyAsked = false;
            fullScheduled = false;
            fullRequested = false;
        }
        if (!scope.isEmpty()) {
            runImport("scoped", () -> job.importScoped(scope), true,
                    () -> pendingScope = scope.merge(pendingScope));
        }
        if (full) {
            runImport("full", job::importFull, retryFull, () -> {
                if (retryFull) {
                    fullRequested = true;
                } else {
                    fullScheduled = true;
                }
            });
        } else if (hourly) {
            runImport("hourly", job::importHourly, false, () -> hourlyAsked = true);
        }
    }

    private void runImport(String kind, BooleanSupplier work, boolean retryOnContention, Runnable restore) {
        try {
            if (work.getAsBoolean() || !retryOnContention) {
                return;
            }
        } catch (RuntimeException e) {
            log.error("The {} deployment-log import failed unexpectedly and will be retried.", kind, e);
        }
        synchronized (pendingLock) {
            restore.run();
        }
        retryLater();
    }

    private void retryLater() {
        if (!running || !retryPending.compareAndSet(false, true)) {
            return;
        }
        log.debug("Retrying pending deployment-log imports in {}.", retryDelay);
        try {
            imports.schedule(this::retry, retryDelay.toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            retryPending.set(false);
            log.debug("This instance is stopping and starts no further deployment-log import.");
        }
    }

    private void retry() {
        retryPending.set(false);
        request();
    }

    private static ScheduledThreadPoolExecutor newExecutor() {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "deployment-log-import-pickup");
            thread.setDaemon(true);
            return thread;
        });
        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        return executor;
    }

    @Override
    public void start() {
        running = true;
        boolean pending;
        synchronized (pendingLock) {
            pending = !pendingScope.isEmpty() || hourlyAsked || fullScheduled || fullRequested;
        }
        if (pending) {
            request();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /**
     * Stops queueing imports, without waiting for the one that may be running. A full run stopped half-way
     * leaves every day it stored complete: each day is a transaction of its own.
     */
    @Override
    public void stop() {
        stopped = true;
        running = false;
        imports.shutdown();
    }
}
