package ch.admin.bit.jeap.doc.domain.architecture.imports;

import ch.admin.bit.jeap.doc.domain.ArchitectureImportProperties;
import ch.admin.bit.jeap.doc.domain.DisplayTime;
import ch.admin.bit.jeap.doc.domain.DocumentationBuildTrigger;
import ch.admin.bit.jeap.doc.domain.custom.CustomDocumentationDeployments;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureImportRepository;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelUpstream;
import ch.admin.bit.jeap.doc.domain.port.ExclusiveWork;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Imports one environment: every registered step, in order, each under its own lock.
 * <p>
 * The model step runs first, because it decides which systems and components exist and therefore which
 * artifacts are orphans. A step that fails does not stop the next one - two kinds of artifact are independent
 * of each other and of the model.
 * <p>
 * The one thing that does stop the steps after it is <b>the instance stopping</b>. A step takes minutes and
 * every deployment falls into one, so it is asked before each step and, through the {@link Deadline}, between
 * the requests of the one running - see {@link ArchitectureImportShutdown}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchitectureImportJob {

    /** The prefix of the lock one step of one environment holds. */
    static final String LOCK_PREFIX = "architectureImport-";

    /**
     * How far apart the clocks of two instances may be for a step to count as imported in a round. The cron
     * fires hourly, so a minute cannot mistake the previous round's attempt for this one's.
     */
    static final Duration ROUND_TOLERANCE = Duration.ofMinutes(1);

    /** What a step reports when another instance has already imported it in this round. */
    private static final StepRun DONE_IN_THIS_ROUND = new StepRun(null, ImportScope.nothing());

    /**
     * Sorted so that the model runs first, whatever order the context happened to register the beans in: it is
     * what decides which systems and components exist, and therefore which artifacts are orphans.
     */
    private final List<ArchitectureImportStep> steps;
    private final ArchitectureModelUpstream upstream;
    private final ArchitectureImportRepository imports;
    private final ArchitectureImportProperties properties;
    private final ExclusiveWork exclusiveWork;
    /**
     * <b>The import is the trigger.</b> A landscape or an artifact that moved is documentation that is out of
     * date, and this is what publishes it minutes later rather than at some later pass - a site fed by an
     * architecture repository is deliberately left out of the reconcile schedule, so nothing else would ask.
     * <p>
     * <b>A scheduled round asks for the systems that moved</b>, and the shell; an import somebody asked for,
     * and the catch-up at startup, ask for every part - see {@link #importScheduledRound}.
     */
    private final DocumentationBuildTrigger buildTrigger;
    /**
     * Whether this instance is stopping. An import asks it between two requests and gives up on the rest -
     * see {@link ArchitectureImportShutdown}.
     */
    private final ArchitectureImportShutdown shutdown;
    /**
     * What follows the deployment of what teams uploaded documentation for, and removes the documentation of
     * what has left - see {@link #followTheModel}.
     */
    private final CustomDocumentationDeployments documentationDeployments;
    private final Clock clock;

    /**
     * The day this instance last asked for every part of an environment after a scheduled round, per
     * environment, in the zone pages show times in. Not stored: an instance that starts asks for every part of
     * each environment after its first round that imports it, which is how a new release reaches every page.
     */
    private final Map<String, LocalDate> askedForEverythingOn = new ConcurrentHashMap<>();

    /** The steps of one environment, model first. */
    private List<ArchitectureImportStep> orderedSteps() {
        return steps.stream()
                .sorted(Comparator.comparing(step -> step.kind() == ArchitectureImportKind.MODEL ? 0 : 1))
                .toList();
    }

    /** The environments an architecture repository is configured for - what the schedule iterates. */
    public List<String> environments() {
        return upstream.environments().stream().sorted().toList();
    }

    /**
     * Imports one environment, whatever the state of it, and asks for its documentation when the chain stored
     * anything.
     */
    public void importEnvironment(String environment) {
        // What a chain that gave up stored is still asked for. The rest of the chain is the next schedule's, on
        // whichever instance is left, and that one asks for what it stores itself.
        askForTheDocumentation(environment, !importChain(environment, null).scope().isEmpty());
    }

    /**
     * Imports every environment for one firing of the schedule, and asks once, at the end, for the
     * documentation the round changed.
     * <p>
     * <b>The schedule fires on every instance.</b> A step that another instance attempted since the round
     * fired is not run again: the lock only keeps two instances from running a step at once, and the second
     * would otherwise run it as soon as the first let go.
     * <p>
     * <b>Only what moved is asked for</b>: the shell and the parts of the systems the steps name - see
     * {@link ImportScope}.
     * <p>
     * <b>Once a day per environment, every part</b>, whether or not anything moved: the first round in which
     * this instance runs a step of the environment, after the day changed or after the instance started. A site
     * fed by an architecture repository is left out of the reconcile schedule, so this is what brings a new
     * release's templates to the parts nothing else asks for, and what corrects a page a scope missed within a
     * day. A part whose content did not move is not generated.
     *
     * @param firedAt when the schedule fired, the same moment on every instance
     */
    public void importScheduledRound(Instant firedAt) {
        Map<String, ImportScope> changed = new LinkedHashMap<>();
        Set<String> importedHere = new HashSet<>();
        // One ask for the round rather than one per environment: a system's part spans every environment of its
        // site, so two environments that changed it would otherwise generate it twice. A round takes minutes.
        // In a finally, so that what the first environments stored is asked for even if a later one throws.
        try {
            for (String environment : environments()) {
                Chain chain = importChain(environment, firedAt);
                changed.put(environment, chain.scope());
                if (chain.ranHere()) {
                    importedHere.add(environment);
                }
                if (chain.gaveUp()) {
                    break;
                }
            }
        } finally {
            askForTheDocumentation(changed, importedHere);
        }
    }

    /**
     * Imports what has never been imported successfully, and leaves the rest alone. This is what the service
     * does once while it starts, so that the first build after a deployment finds a model.
     */
    public void importWhatIsMissing() {
        for (String environment : environments()) {
            boolean stored = false;
            for (ArchitectureImportStep step : orderedSteps()) {
                if (imports.state(environment, step.kind()).hasEverSucceeded()) {
                    continue;
                }
                if (giveUp(step, environment)) {
                    askForTheDocumentation(environment, stored);
                    return;
                }
                log.info("The {} of the environment {} has never been imported; importing it now.",
                        step.kind(), environment);
                StepRun run = runUnderLock(step, environment, null);
                stored |= storedAnything(run);
                followTheModel(step, environment, run);
            }
            askForTheDocumentation(environment, stored);
        }
    }

    /**
     * Runs every step of one environment, model first, and says what the steps changed.
     *
     * @param roundFiredAt when the scheduled round this chain belongs to fired, or null when it belongs to none
     */
    private Chain importChain(String environment, Instant roundFiredAt) {
        ImportScope scope = ImportScope.nothing();
        int doneElsewhere = 0;
        boolean ranHere = false;
        List<ArchitectureImportStep> chain = orderedSteps();
        for (ArchitectureImportStep step : chain) {
            if (giveUp(step, environment)) {
                return new Chain(scope, true, ranHere);
            }
            StepRun run = runUnderLock(step, environment, roundFiredAt);
            if (run == DONE_IN_THIS_ROUND) {
                doneElsewhere++;
                continue;
            }
            ranHere |= run != null;
            if (storedAnything(run)) {
                scope = scope.and(run.scope());
            }
            followTheModel(step, environment, run);
        }
        if (doneElsewhere == chain.size()) {
            log.info("The environment {} was already imported in this round by another instance.", environment);
        }
        return new Chain(scope, false, ranHere);
    }

    /**
     * What one environment's chain changed, whether it gave up before its end because the instance is
     * stopping, and whether this instance ran any of its steps - rather than finding all of them done or held
     * by another instance.
     */
    private record Chain(ImportScope scope, boolean gaveUp, boolean ranHere) {
    }

    /**
     * The schedule fires on every instance at the same moment, so without this four instances would each fetch
     * the whole landscape and then race to write it. An instance that does not get the lock does nothing at
     * all: another one is importing into the same database, and what it stores is what this instance's builds
     * will read either way.
     * <p>
     * The lock is taken before the first request and released after the last write, so that no two instances
     * are ever fetching and writing the same environment at once.
     */
    private StepRun runUnderLock(ArchitectureImportStep step, String environment, Instant roundFiredAt) {
        String lock = LOCK_PREFIX + environment + "-" + step.kind();
        try {
            // An empty result means another instance holds the lock, not that the step reported nothing.
            Optional<StepRun> run = exclusiveWork.underLock(lock, properties.getLockLease(),
                    () -> attemptedInThisRound(step, environment, roundFiredAt) ? DONE_IN_THIS_ROUND
                            : step.runReporting(environment, Deadline.of(properties.getTimeout(),
                                    shutdown::isStopping)));
            if (run.isEmpty()) {
                log.debug("Another instance is importing the {} of the environment {}.", step.kind(),
                        environment);
            }
            return run.orElse(null);
        } catch (RuntimeException e) {
            if (shutdown.isStopping() || Thread.currentThread().isInterrupted()) {
                // The ordinary end of an import on a deployment: the thread was interrupted before the step
                // could stop by itself, and everything it touches - the request in flight, the lock, the write
                // - fails at once. Nobody has to act on it, so it is not reported as though somebody did.
                log.info("The import of the {} of the environment {} was cut short: this instance is stopping. "
                         + "What is stored goes on being generated from, and the next schedule imports the "
                         + "rest.", step.kind(), environment);
                return null;
            }
            // A step is meant to report what went wrong rather than throw, so reaching here is a defect in one
            // - but it must still not stop the steps after it, and it must never reach a build.
            log.error("The import of the {} of the environment {} failed unexpectedly. The other kinds are "
                      + "imported all the same, and what is stored goes on being generated from.",
                    step.kind(), environment, e);
            return null;
        }
    }

    /**
     * Whether this step's run put something in the database that a page would read.
     * <p>
     * <b>{@code REPLACED} and nothing else</b>, which is what that outcome means: something changed and was
     * written. A null outcome is a step another instance was holding, or one that threw - neither says
     * anything was stored by this instance.
     * <p>
     * <b>{@code PARTIAL} deliberately does not count</b>, and it is worth saying why, because it is tempting:
     * an artifact step reports it whenever <i>any</i> entry of its index could not be replicated, whether or
     * not the run stored the rest. Counting it would ask for every part of the site on every run for as long
     * as one component's specification stays unfetchable - an hourly content pass over every system of the
     * landscape that publishes nothing. The ordinary recovery needs none of it: the run in which a failing
     * fetch finally succeeds stores it and reports {@code REPLACED}. What is left over is the run that stores
     * one artifact while another is still unfetchable; that one is not published until something else moves,
     * and telling the two apart needs a signal the outcome does not carry today.
     */
    private static boolean storedAnything(StepRun run) {
        return run != null && run.outcome() == ImportOutcome.REPLACED;
    }

    /**
     * Whether another instance attempted this step since the round fired. Asked under the step's lock, so the
     * answer cannot change before the step would run. The attempt is recorded when the run ends, and a run of
     * this round ends after the round fired; the tolerance is for the clocks of two instances.
     * <p>
     * <b>Every outcome counts</b>, deliberately. A step that failed on one instance would fail the same way on
     * the next a minute later. And {@code PARTIAL} is often lasting: one specification that cannot be fetched
     * makes every run partial, so running it again would mean a second run on another instance every hour. What
     * that costs is the step an instance was stopping in, which the next round finishes.
     */
    private boolean attemptedInThisRound(ArchitectureImportStep step, String environment, Instant roundFiredAt) {
        if (roundFiredAt == null) {
            return false;
        }
        Instant attempted = imports.state(environment, step.kind()).lastAttemptAt();
        if (attempted == null || attempted.isBefore(roundFiredAt.minus(ROUND_TOLERANCE))) {
            return false;
        }
        log.debug("The {} of the environment {} was already imported in this round, at {}.", step.kind(),
                environment, attempted);
        return true;
    }

    /**
     * Follows the deployment of what teams uploaded documentation for, once the model of this environment was
     * imported successfully.
     * <p>
     * <b>Also when the model was unchanged</b>: documentation uploaded since the last import is awaiting a
     * deployment that may already be in the model. And <b>not</b> after a model step that failed, stopped
     * early or ran on another instance - what is stored is then not known to be the landscape, and the
     * instance that did import it follows it itself.
     */
    private void followTheModel(ArchitectureImportStep step, String environment, StepRun run) {
        ImportOutcome outcome = run == null ? null : run.outcome();
        if (step.kind() != ArchitectureImportKind.MODEL
            || (outcome != ImportOutcome.REPLACED && outcome != ImportOutcome.UNCHANGED)) {
            return;
        }
        try {
            documentationDeployments.followTheArchitectureOf(environment);
        } catch (RuntimeException e) {
            log.warn("The environment {} was imported, but the deployment of the documented subjects could not "
                     + "be followed. The next import tries again.", environment, e);
        }
    }

    /**
     * Asks for the documentation of this environment to be published, once the whole chain has run.
     * <p>
     * <b>Here and not in the step that stored something</b>, for two reasons. A build asked for by the model
     * step would start while the artifacts and the message schemas of the same environment were still being
     * fetched, and publish the landscape beside the artifacts of the run before it. And a run in which the
     * model is unchanged while an artifact is newly replicated - a schema whose first fetch failed and whose
     * second succeeded - would ask for nothing at all, leaving the page that says the schema is missing up
     * until the landscape happened to move: a site an architecture repository feeds is left out of the
     * reconcile schedule, so nothing else asks.
     * <p>
     * <b>After every write of the chain</b>, so that a build claimed a moment later reads what this run
     * stored rather than what it replaced - the state row is what the landscape a build reads is held under.
     * <p>
     * Every part, because which of them the run changed is not asked: a part is one system, and a part whose
     * content has not moved is not generated. A failure here does not fail the import - what was stored is
     * stored, and the next import asks again.
     */
    private void askForTheDocumentation(String environment, boolean stored) {
        if (!stored) {
            return;
        }
        try {
            int parts = buildTrigger.requestBecauseTheArchitectureWasImported(environment);
            if (parts > 0) {
                log.info("The import of the environment {} asked for {} part(s) of the documentation to be "
                         + "built.", environment, parts);
            }
        } catch (RuntimeException e) {
            log.warn("The environment {} was imported, but the documentation it changes could not be asked "
                     + "for. The next import asks again.", environment, e);
        }
    }

    /**
     * Asks once for what a scheduled round changed, in every environment it imported. Every part of an
     * environment this instance imported and has not asked everything for today - see
     * {@link #importScheduledRound}.
     */
    private void askForTheDocumentation(Map<String, ImportScope> changed, Set<String> importedHere) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), DisplayTime.zone());
        Map<String, ImportScope> asked = new LinkedHashMap<>();
        List<String> everything = new ArrayList<>();
        List<String> namedWhole = new ArrayList<>();
        changed.forEach((environment, scope) -> {
            if (importedHere.contains(environment) && !today.equals(askedForEverythingOn.get(environment))) {
                asked.put(environment, ImportScope.everything());
                everything.add(environment);
            } else if (!scope.isEmpty()) {
                asked.put(environment, scope);
                if (scope.wholeEnvironment()) {
                    namedWhole.add(environment);
                }
            }
        });
        if (asked.isEmpty()) {
            return;
        }
        try {
            int parts = buildTrigger.requestBecauseTheArchitectureWasImported(asked);
            everything.forEach(environment -> askedForEverythingOn.put(environment, today));
            // Why every part was asked for is said here, once per round, because it is what tells whether the
            // scoped asks pay off: the daily ask is expected, a step naming the whole environment every hour is not.
            log.info("The scheduled import of the environments {} asked for {} part(s) of the documentation to "
                     + "be built{}{}.", asked.keySet(), parts,
                    everything.isEmpty() ? "" : ", every part of " + everything + " as it does once a day",
                    namedWhole.isEmpty() ? "" : ", every part of " + namedWhole + " because a step named the "
                                                + "whole environment");
        } catch (RuntimeException e) {
            log.warn("The environments {} were imported, but the documentation they change could not be asked "
                     + "for. The next change asks for it, and every part is asked for once a day.",
                    asked.keySet(), e);
        }
    }

    /**
     * Whether to stop before this step, because the instance is. The kinds of one environment run one after
     * another and each takes minutes, so a stopping instance would otherwise start a step it cannot finish -
     * and be interrupted in it.
     */
    private boolean giveUp(ArchitectureImportStep step, String environment) {
        if (!shutdown.isStopping()) {
            return false;
        }
        log.info("The import of the environment {} stops before its {}: this instance is stopping. What is "
                 + "stored goes on being generated from, and the next schedule imports the rest.",
                environment, step.kind());
        return true;
    }
}
