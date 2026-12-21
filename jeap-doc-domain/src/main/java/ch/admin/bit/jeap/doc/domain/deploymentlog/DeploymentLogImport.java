package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DeploymentLogImportProperties;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportMetrics;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUnavailableException;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream.Fetch;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Imports the Deployment Log Service's {@code /docs-api} into this service's own tables.
 * <p>
 * Three runs share this class. The <b>scoped</b> run reads only what webhook calls named. The <b>hourly</b> run
 * reads the environments, both indexes and what moved in them, and the days of the last {@code days-back} days.
 * The <b>full</b> run reads the same over every day. Every read is conditional where the upstream allows it. Both
 * scheduled runs read a stored day of their window that the index no longer lists, and remove it only when it
 * answers {@code 404}.
 * <p>
 * <b>Nothing here throws.</b> A failure is logged at {@code ERROR}, naming the resource and the answer, and
 * recorded as the run's outcome; what is stored is kept, and the published site stays served.
 * <p>
 * Runs one at a time per instance, and under the import's lock across instances - see
 * {@link DeploymentLogImportJob}.
 */
@Slf4j
@Component
public class DeploymentLogImport {

    static final String RESOURCE = "resource";
    static final String DAY = "day";
    static final String DEPLOYMENT = "deployment";
    private static final int MAX_CONSECUTIVE_FAILURES = 5;

    private final DeploymentLogUpstream upstream;
    private final DeploymentLogResourceRepository resources;
    private final DeploymentLogDeploymentRepository deployments;
    private final DeploymentLogImportRepository imports;
    private final DeploymentLogImportMetrics metrics;
    private final DeploymentLogImportProperties properties;
    private final Clock clock;

    public DeploymentLogImport(DeploymentLogUpstream upstream, DeploymentLogResourceRepository resources,
                               DeploymentLogDeploymentRepository deployments, DeploymentLogImportRepository imports,
                               DeploymentLogImportMetrics metrics, DeploymentLogImportProperties properties,
                               Clock clock) {
        properties.check();
        this.upstream = upstream;
        this.resources = resources;
        this.deployments = deployments;
        this.imports = imports;
        this.metrics = metrics;
        this.properties = properties;
        this.clock = clock;
    }

    /** Whether a Deployment Log Service is configured for this instance at all. */
    public boolean isConfigured() {
        return upstream.isConfigured();
    }

    /**
     * The hourly run, or a full run until a full run has completed: ended with nothing failed. A day that failed
     * to be read is read again the next hour, not the next night; an item the upstream delivers unusably is skipped
     * every time, and does not keep the hourly run reading every day for ever.
     *
     * @return whether a build should be asked for: always, unless nothing at all could be read. The display
     * windows of the pages are measured back in whole days, so they move at midnight without any change of the
     * data, and a build over unchanged pages is skipped by its content hash.
     */
    public boolean hourly() {
        if (!isConfigured()) {
            return false;
        }
        if (!imports.state(DeploymentLogImportRun.FULL).hasEverCompleted()) {
            log.info("No full deployment-log import has completed yet, so the hourly one reads every day.");
            return full();
        }
        LocalDate from = LocalDate.now(clock).minusDays(properties.getDaysBack());
        return reconcile(DeploymentLogImportRun.HOURLY, from) != DeploymentLogImportOutcome.FAILED;
    }

    /**
     * The full reconciliation over every day.
     *
     * @return whether a build should be asked for, as for {@link #hourly()}
     */
    public boolean full() {
        if (!isConfigured()) {
            return false;
        }
        return reconcile(DeploymentLogImportRun.FULL, null) != DeploymentLogImportOutcome.FAILED;
    }

    /**
     * Reads what webhook calls named, and nothing else.
     *
     * @return whether something was stored, and a build should therefore be asked for
     */
    public boolean scoped(DeploymentLogImportScope scope) {
        if (!isConfigured() || scope.isEmpty()) {
            return false;
        }
        Instant startedAt = clock.instant();
        Tally tally = new Tally();
        for (DeploymentLogImportScope.DeploymentNotice notice : scope.deployments()) {
            step(tally, "the deployment '%s'".formatted(notice.externalId()), () -> replicateDeployment(notice, tally));
        }
        for (String system : scope.versionFlowSystems()) {
            step(tally, "the version flows of '%s'".formatted(system),
                    () -> replicateResource(DeploymentLogResourceKind.VERSION_FLOWS, system, tally));
        }
        for (String system : scope.currentStateSystems()) {
            step(tally, "the current state of '%s'".formatted(system),
                    () -> replicateResource(DeploymentLogResourceKind.CURRENT_STATE, system, tally));
        }
        for (String project : scope.jiraProjects()) {
            step(tally, "the Jira issues of '%s'".formatted(project),
                    () -> replicateResource(DeploymentLogResourceKind.JIRA_ISSUES, project, tally));
        }
        DeploymentLogImportOutcome outcome = finish(DeploymentLogImportRun.SCOPED, startedAt, tally);
        log.debug("The scoped deployment-log import of {} ended {}.", scope, outcome);
        return tally.changed();
    }

    private DeploymentLogImportOutcome reconcile(DeploymentLogImportRun run, LocalDate from) {
        Instant startedAt = clock.instant();
        Tally tally = new Tally();
        step(tally, "the environments", () -> replicateResource(DeploymentLogResourceKind.ENVIRONMENTS, null, tally));
        step(tally, "the systems", () -> replicateIndex(DeploymentLogResourceKind.SYSTEMS_INDEX, tally));
        step(tally, "the Jira projects", () -> replicateIndex(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, tally));
        step(tally, "the deployment days", () -> replicateDays(from, tally));
        DeploymentLogImportOutcome outcome = finish(run, startedAt, tally);
        if (outcome == DeploymentLogImportOutcome.CHANGED || outcome == DeploymentLogImportOutcome.PARTIAL) {
            log.info("The {} deployment-log import ended {} ({}): {}.", run.name().toLowerCase(), outcome,
                    Duration.between(startedAt, clock.instant()), tally);
        } else {
            log.debug("The {} deployment-log import ended {}: {}.", run.name().toLowerCase(), outcome, tally);
        }
        return outcome;
    }

    /**
     * Runs one step and records its failure rather than letting it end the run: the environments failing must
     * not keep the days from being read.
     */
    private static void step(Tally tally, String subject, Runnable work) {
        if (tally.stopReading()) {
            tally.notAttempted++;
            return;
        }
        try {
            work.run();
            tally.succeeded();
            tally.consecutiveFailures = 0;
        } catch (DeploymentLogUnavailableException e) {
            tally.upstreamFailed(subject, e.getMessage());
        } catch (RuntimeException e) {
            // Anything the writes throw - a constraint the upstream data violates, a database that went away.
            log.error("The deployment-log import could not store {}. What is stored is kept.", subject, e);
            tally.failed(subject, e.getMessage());
            tally.consecutiveFailures = 0;
        }
    }

    private void replicateResource(DeploymentLogResourceKind kind, String key, Tally tally) {
        Optional<DeploymentLogResourceRef> stored = resources.findRef(kind, key);
        switch (upstream.resource(kind, key, stored.map(DeploymentLogResourceRef::etag).orElse(null))) {
            case Fetch.Stored<DeploymentLogResource>(DeploymentLogResource resource) -> {
                resources.store(List.of(resource));
                tally.count(RESOURCE, "stored", 1);
            }
            case Fetch.Unchanged<DeploymentLogResource>() when stored.isPresent() -> {
                resources.confirm(List.of(stored.get()), clock.instant());
                tally.count(RESOURCE, "unchanged", 1);
            }
            case Fetch.Unchanged<DeploymentLogResource>() ->
                    tally.skipped(RESOURCE, "%s answered \"not modified\" to an unconditional request".formatted(kind));
            case Fetch.Gone<DeploymentLogResource>() ->
                    // A system the call named may have been renamed or merged since. The next hourly run reads
                    // the index, which knows.
                    log.debug("The Deployment Log Service has no {} '{}'.", kind, key);
            case Fetch.Skipped<DeploymentLogResource>(String reason) -> tally.skipped(RESOURCE, reason);
        }
    }

    /**
     * Stores each changed resource as it arrives. The index tag and removals are committed together
     * only after every listed resource has been accounted for.
     */
    private void replicateIndex(DeploymentLogResourceKind indexKind, Tally tally) {
        Optional<DeploymentLogResourceRef> storedIndex = resources.findRef(indexKind, null);
        DeploymentLogResource index;
        switch (upstream.resource(indexKind, null, storedIndex.map(DeploymentLogResourceRef::etag).orElse(null))) {
            case Fetch.Stored<DeploymentLogResource>(DeploymentLogResource fetched) -> index = fetched;
            case Fetch.Unchanged<DeploymentLogResource>() when storedIndex.isPresent() -> {
                resources.confirm(List.of(storedIndex.get()), clock.instant());
                tally.count(RESOURCE, "unchanged", 1);
                return;
            }
            case Fetch.Unchanged<DeploymentLogResource>() -> throw new DeploymentLogUnavailableException(
                    "The %s answered \"not modified\" to an unconditional request.".formatted(indexKind));
            case Fetch.Gone<DeploymentLogResource>() -> throw new DeploymentLogUnavailableException(
                    "The %s answered 404.".formatted(indexKind));
            case Fetch.Skipped<DeploymentLogResource>(String reason) -> throw new DeploymentLogUnavailableException(
                    "The %s could not be used: %s.".formatted(indexKind, reason));
        }

        List<DeploymentLogResourceRef> listed = upstream.entriesOf(index);
        Map<DeploymentLogResourceRef.Identity, DeploymentLogResourceRef> stored = new LinkedHashMap<>();
        indexKind.listedKinds().forEach(kind -> resources.findRefs(kind).forEach(ref -> stored.put(ref.identity(), ref)));
        List<DeploymentLogResourceRef> confirmed = new ArrayList<>();
        int skipped = 0;
        Set<DeploymentLogResourceRef.Identity> listedIdentities = new HashSet<>();
        for (DeploymentLogResourceRef entry : listed) {
            listedIdentities.add(entry.identity());
            DeploymentLogResourceRef known = stored.get(entry.identity());
            if (entry.hasSameContentAs(known)) {
                confirmed.add(known);
                continue;
            }
            switch (upstream.resource(entry.kind(), entry.key(), known == null ? null : known.etag())) {
                case Fetch.Stored<DeploymentLogResource>(DeploymentLogResource resource) -> {
                    resources.store(List.of(resource));
                    tally.count(RESOURCE, "stored", 1);
                }
                // The index lags its resources: a resource may answer with a newer tag than the index lists.
                case Fetch.Unchanged<DeploymentLogResource>() when known != null -> confirmed.add(known);
                case Fetch.Unchanged<DeploymentLogResource>(), Fetch.Gone<DeploymentLogResource>() -> skipped++;
                case Fetch.Skipped<DeploymentLogResource>(String reason) -> {
                    log.debug("The {} '{}' is not replicated: {}", entry.kind(), entry.key(), reason);
                    skipped++;
                }
            }
        }
        resources.confirm(confirmed, clock.instant());
        tally.count(RESOURCE, "unchanged", confirmed.size());
        if (skipped > 0) {
            tally.skipped(RESOURCE, "%d of the %d resources the %s lists could not be read"
                    .formatted(skipped, listed.size(), indexKind), skipped);
            return;
        }
        List<DeploymentLogResourceRef> gone = new ArrayList<>();
        for (DeploymentLogResourceRef ref : stored.values()) {
            if (!listedIdentities.contains(ref.identity())) {
                if (!(upstream.resource(ref.kind(), ref.key(), ref.etag()) instanceof Fetch.Gone<?>)) {
                    throw new DeploymentLogUnavailableException(("The %s omits %s '%s', but its endpoint did not "
                            + "answer 404. Nothing is removed.")
                            .formatted(indexKind, ref.kind(), ref.key()));
                }
                gone.add(ref);
            }
        }
        resources.replace(index, gone);
        if (!gone.isEmpty()) {
            log.info("Removed {} resource(s) the {} of the Deployment Log Service no longer lists: {}.", gone.size(),
                    indexKind, gone.stream().map(DeploymentLogResourceRef::key).toList());
        }
        tally.count(RESOURCE, "stored", 1);
        tally.count(RESOURCE, "removed", gone.size());
    }

    private void replicateDays(LocalDate from, Tally tally) {
        List<DeploymentLogDayEntry> listed = upstream.days(from);
        Map<LocalDate, DeploymentLogDay> stored = new LinkedHashMap<>();
        deployments.days(from).forEach(day -> stored.put(day.day(), day));
        Set<LocalDate> missing = new HashSet<>(stored.keySet());
        List<LocalDate> toRead = new ArrayList<>();
        for (DeploymentLogDayEntry entry : listed) {
            missing.remove(entry.day());
            if (!EntityTags.same(entry.etag(), etagOf(stored.get(entry.day())))) {
                toRead.add(entry.day());
            }
        }
        tally.count(DAY, "unchanged", listed.size() - toRead.size());
        // The index can lag. Only the day endpoint's 404 confirms a deletion.
        toRead.addAll(missing);
        fetchDays(toRead, stored, tally);
    }

    private void fetchDays(List<LocalDate> days, Map<LocalDate, DeploymentLogDay> stored, Tally tally) {
        if (days.isEmpty()) {
            return;
        }
        int threads = Math.min(properties.getDayConcurrency(), days.size());
        AtomicInteger counter = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(threads, runnable -> {
            Thread thread = new Thread(runnable, "deployment-log-day-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        try {
            var completed = new ExecutorCompletionService<DayResult>(pool);
            int submitted = 0;
            int received = 0;
            boolean stopped = false;
            tally.consecutiveFailures = 0;
            while (true) {
                while (!stopped && submitted < days.size() && submitted - received < threads) {
                    LocalDate day = days.get(submitted++);
                    completed.submit(() -> fetchDay(day, stored.get(day)));
                }
                if (received == submitted) {
                    break;
                }
                DayResult result = completed.take().get();
                received++;
                tally.dayResult(result);
                stopped |= tally.stopReading();
            }
            tally.notAttempted += days.size() - submitted;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("The deployment day import was interrupted.", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("The deployment day import failed.", e.getCause());
        } finally {
            pool.shutdownNow();
        }
    }

    private DayResult fetchDay(LocalDate day, DeploymentLogDay stored) {
        String knownEtag = etagOf(stored);
        try {
            return switch (upstream.day(day, knownEtag)) {
                case Fetch.Stored<DeploymentLogDayContent>(DeploymentLogDayContent content) -> {
                    deployments.replaceDay(content, clock.instant());
                    yield DayResult.of(day, DayResult.Kind.STORED);
                }
                case Fetch.Unchanged<DeploymentLogDayContent>() when knownEtag != null -> {
                    // The index lags its days: the day still answers with the tag stored.
                    deployments.confirmDay(day, clock.instant());
                    yield DayResult.of(day, DayResult.Kind.UNCHANGED);
                }
                case Fetch.Unchanged<DeploymentLogDayContent>() ->
                        DayResult.skipped(day, "it answered \"not modified\" to an unconditional request");
                case Fetch.Gone<DeploymentLogDayContent>() -> {
                    // A day answers 404 only when no deployment started on it any more.
                    deployments.removeDays(List.of(day));
                    yield DayResult.of(day, DayResult.Kind.REMOVED);
                }
                case Fetch.Skipped<DeploymentLogDayContent>(String reason) -> DayResult.skipped(day, reason);
            };
        } catch (DeploymentLogUnavailableException e) {
            return new DayResult(day, DayResult.Kind.UNAVAILABLE, e.getMessage());
        } catch (RuntimeException e) {
            log.error("The deployment-log import could not store the day {}.", day, e);
            return DayResult.failed(day, e.getMessage());
        }
    }

    /**
     * Reads one deployment a webhook call named, unless the stored one already carries the tag the call named.
     * <p>
     * The Deployment Log Service reads from its read replica, which lags its writer slightly. So an answer that
     * does not carry the named tag - an older version, a {@code 304} against the older one, or a {@code 404} for
     * a deployment just recorded - is asked once more after a short pause. Whatever the second answer is, the
     * day is marked stale, so the next hourly run reads it again.
     */
    private void replicateDeployment(DeploymentLogImportScope.DeploymentNotice notice, Tally tally) {
        String known = deployments.etagOf(notice.externalId()).orElse(null);
        if (notice.etag() != null && EntityTags.same(known, notice.etag())) {
            tally.count(DEPLOYMENT, "unchanged", 1);
            return;
        }
        Fetch<DeploymentLogDeployment> answer = upstream.deployment(notice.externalId(), known);
        if (notice.etag() != null && !carries(answer, notice.etag())) {
            pause();
            answer = upstream.deployment(notice.externalId(), known);
        }
        deployments.markDayStale(notice.day());
        switch (answer) {
            case Fetch.Stored<DeploymentLogDeployment>(DeploymentLogDeployment deployment) -> {
                deployments.store(deployment, clock.instant());
                if (!deployment.day().equals(notice.day())) {
                    deployments.markDayStale(deployment.day());
                }
                tally.count(DEPLOYMENT, "stored", 1);
            }
            case Fetch.Unchanged<DeploymentLogDeployment>() when known != null ->
                    tally.count(DEPLOYMENT, "unchanged", 1);
            case Fetch.Unchanged<DeploymentLogDeployment>() ->
                    tally.skipped(DEPLOYMENT, ("the deployment '%s' answered \"not modified\" to an unconditional "
                                               + "request").formatted(notice.externalId()), 1);
            case Fetch.Gone<DeploymentLogDeployment>() ->
                    // Not there even after the pause. The hourly run reads its day, which is marked stale.
                    log.debug("The Deployment Log Service does not have the deployment '{}' yet.",
                            notice.externalId());
            case Fetch.Skipped<DeploymentLogDeployment>(String reason) -> tally.skipped(DEPLOYMENT, reason, 1);
        }
    }

    private static boolean carries(Fetch<DeploymentLogDeployment> answer, String etag) {
        return answer instanceof Fetch.Stored<DeploymentLogDeployment>(DeploymentLogDeployment deployment)
               && EntityTags.same(deployment.etag(), etag);
    }

    private void pause() {
        try {
            Thread.sleep(properties.getReplicaLagPause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private DeploymentLogImportOutcome finish(DeploymentLogImportRun run, Instant startedAt, Tally tally) {
        DeploymentLogImportOutcome outcome = tally.outcome();
        Instant now = clock.instant();
        DeploymentLogImportState before = imports.state(run);
        String reason = tally.failureReason();
        if (tally.upstreamFailures > 0) {
            log.error("The {} deployment-log import ended {}: {} What is stored is kept.", run, outcome, reason);
        }
        long deploymentCount = run == DeploymentLogImportRun.SCOPED ? lastScheduledCount() : deployments.count();
        imports.save(before.finished(deploymentCount, now, outcome, tally.complete(), reason));
        tally.counts.forEach((item, byOutcome) -> byOutcome.forEach((what, count) -> metrics.items(item, what, count)));
        metrics.imported(run, outcome, Duration.between(startedAt, now));
        return outcome;
    }

    private long lastScheduledCount() {
        DeploymentLogImportState hourly = imports.state(DeploymentLogImportRun.HOURLY);
        DeploymentLogImportState full = imports.state(DeploymentLogImportRun.FULL);
        if (hourly.lastAttemptAt() == null) {
            return full.deploymentCount();
        }
        return full.lastAttemptAt() != null && full.lastAttemptAt().isAfter(hourly.lastAttemptAt())
                ? full.deploymentCount() : hourly.deploymentCount();
    }

    private static String etagOf(DeploymentLogDay day) {
        return day == null ? null : day.etag();
    }

    /** What one day's read came to. */
    private record DayResult(LocalDate day, Kind kind, String reason) {

        enum Kind { STORED, UNCHANGED, REMOVED, SKIPPED, UNAVAILABLE, FAILED }

        static DayResult of(LocalDate day, Kind kind) {
            return new DayResult(day, kind, null);
        }

        static DayResult skipped(LocalDate day, String reason) {
            return new DayResult(day, Kind.SKIPPED, reason);
        }

        static DayResult failed(LocalDate day, String reason) {
            return new DayResult(day, Kind.FAILED, reason);
        }
    }

    /** What one run did, counted as it goes. Used on the run's own thread only. */
    private static final class Tally {

        private final Map<String, Map<String, Integer>> counts = new LinkedHashMap<>();
        private final StringJoiner problems = new StringJoiner("; ");
        private int consecutiveFailures;
        private int upstreamFailures;
        private int notAttempted;
        private String firstUpstreamFailure;
        private int succeededSteps;
        private int failedSteps;

        void succeeded() {
            succeededSteps++;
        }

        void failed(String subject, String reason) {
            failedSteps++;
            problem("%s: %s".formatted(subject, reason));
        }

        void upstreamFailed(String subject, String reason) {
            if (upstreamFailures++ == 0) {
                firstUpstreamFailure = "%s: %s".formatted(subject, reason);
            }
            failedSteps++;
            consecutiveFailures++;
        }

        boolean stopReading() {
            return consecutiveFailures >= MAX_CONSECUTIVE_FAILURES;
        }

        void dayResult(DayResult result) {
            if (result.kind() != DayResult.Kind.UNAVAILABLE) {
                consecutiveFailures = 0;
            }
            switch (result.kind()) {
                case STORED -> count(DAY, "stored", 1);
                case UNCHANGED -> count(DAY, "unchanged", 1);
                case REMOVED -> count(DAY, "removed", 1);
                case SKIPPED -> skipped(DAY, "the day %s: %s".formatted(result.day(), result.reason()));
                case UNAVAILABLE -> upstreamFailed("the day " + result.day(), result.reason());
                case FAILED -> failed("the day " + result.day(), result.reason());
            }
        }

        private void problem(String reason) {
            if (problems.length() < 2000) {
                problems.add(reason);
            }
        }

        void count(String item, String outcome, int count) {
            if (count > 0) {
                counts.computeIfAbsent(item, ignored -> new LinkedHashMap<>()).merge(outcome, count, Integer::sum);
            }
        }

        void skipped(String item, String reason) {
            skipped(item, reason, 1);
        }

        void skipped(String item, String reason, int count) {
            count(item, "skipped", count);
            problem(reason);
        }

        /** Whether nothing failed - skipped items allowed. */
        boolean complete() {
            return failedSteps == 0;
        }

        boolean changed() {
            return counts.values().stream().anyMatch(byOutcome ->
                    byOutcome.containsKey("stored") || byOutcome.containsKey("removed"));
        }

        DeploymentLogImportOutcome outcome() {
            if (failedSteps > 0 && succeededSteps == 0) {
                return DeploymentLogImportOutcome.FAILED;
            }
            if (failedSteps > 0 || problems.length() > 0) {
                return DeploymentLogImportOutcome.PARTIAL;
            }
            return changed() ? DeploymentLogImportOutcome.CHANGED : DeploymentLogImportOutcome.UNCHANGED;
        }

        String failureReason() {
            if (problems.length() == 0 && upstreamFailures == 0) {
                return null;
            }
            String summary = upstreamFailures == 0 ? "" : "%d upstream failure(s), %d item(s) not attempted. First: %s"
                    .formatted(upstreamFailures, notAttempted, firstUpstreamFailure);
            String joined = summary.isEmpty() ? problems.toString()
                    : problems.length() == 0 ? summary : summary + "; " + problems;
            return joined.length() <= 2000 ? joined : joined.substring(0, 2000) + " ...";
        }

        @Override
        public String toString() {
            return counts.isEmpty() ? "nothing read" : counts.toString();
        }
    }
}
