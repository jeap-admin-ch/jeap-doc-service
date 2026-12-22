package ch.admin.bit.jeap.doc.domain.architecture.imports;

import ch.admin.bit.jeap.doc.domain.architecture.DocumentedMessage;
import ch.admin.bit.jeap.doc.domain.architecture.SystemTopology;
import ch.admin.bit.jeap.doc.domain.ArchitectureImportProperties;
import ch.admin.bit.jeap.doc.domain.DocumentationBuildTrigger;
import ch.admin.bit.jeap.doc.domain.custom.CustomDocumentationDeployments;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureImportRepository;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelUpstream;
import ch.admin.bit.jeap.doc.domain.port.ExclusiveWork;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * What the job guarantees about its steps, which nothing else asserts.
 * <p>
 * The order they run in, the lock each one takes, and that one of them throwing does not cost the others their
 * turn - all three came out of a review, and all three are the kind of thing an unrelated refactoring undoes
 * without anybody noticing.
 */
class ArchitectureImportJobTest {

    private static final String ENVIRONMENT = "dev";
    private static final String OTHER_ENVIRONMENT = "prod";
    private static final Instant FIRED_AT = Instant.parse("2026-09-03T05:45:00Z");

    private RecordingStep model;
    private RecordingStep openApi;
    private RecordingStep databaseSchema;
    private RecordingLocks locks;
    private InMemoryImports imports;
    private ArchitectureImportProperties properties;
    private ArchitectureImportShutdown shutdown;
    private RecordingTrigger trigger;
    private CustomDocumentationDeployments documentationDeployments;
    private final MovableClock clock = new MovableClock(FIRED_AT.plusSeconds(5));
    /** The environments the architecture repository is configured for. */
    private Set<String> environments = Set.of(ENVIRONMENT);

    /**
     * The log of the job, because two of its guarantees are levels and nothing else can see them.
     */
    private ListAppender<ILoggingEvent> logged;
    private Level levelBeforeTheTest;

    @BeforeEach
    void setUp() {
        captureTheLog();
        model = new RecordingStep(ArchitectureImportKind.MODEL);
        openApi = new RecordingStep(ArchitectureImportKind.OPENAPI_SPEC);
        databaseSchema = new RecordingStep(ArchitectureImportKind.DATABASE_SCHEMA);
        trigger = new RecordingTrigger();
        documentationDeployments = mock(CustomDocumentationDeployments.class);
        locks = new RecordingLocks(true);
        imports = new InMemoryImports();
        properties = new ArchitectureImportProperties();
        shutdown = new ArchitectureImportShutdown();
        shutdown.start();
    }

    private void captureTheLog() {
        Logger logger = (Logger) LoggerFactory.getLogger(ArchitectureImportJob.class);
        logged = new ListAppender<>();
        logged.start();
        levelBeforeTheTest = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        logger.addAppender(logged);
    }

    /**
     * A logger is global: a capture left in place accumulates appenders over the class, and the level stays
     * turned down for every test that runs after these in the same JVM.
     */
    @AfterEach
    void restoreTheLogger() {
        Logger logger = (Logger) LoggerFactory.getLogger(ArchitectureImportJob.class);
        logger.detachAppender(logged);
        logger.setLevel(levelBeforeTheTest);
        logged.stop();
    }

    /**
     * The model decides which systems and components exist, and therefore which artifacts are orphans. It has
     * to run first however the context happened to register the beans - which is why the job sorts rather than
     * trusting the injected order.
     */
    @Test
    void importEnvironment_whateverOrderTheStepsWereRegisteredIn_thenTheModelRunsFirst() {
        jobOf(databaseSchema, openApi, model).importEnvironment(ENVIRONMENT);

        assertThat(ranInOrder()).startsWith(ArchitectureImportKind.MODEL);
    }

    @Test
    void importEnvironment_thenEveryKindRuns() {
        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(ranInOrder()).containsExactlyInAnyOrder(ArchitectureImportKind.MODEL,
                ArchitectureImportKind.OPENAPI_SPEC, ArchitectureImportKind.DATABASE_SCHEMA);
    }

    /** One lock per environment and kind, so two environments never wait for each other. */
    @Test
    void importEnvironment_thenEachStepTakesItsOwnLock() {
        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(locks.taken).containsExactlyInAnyOrder(
                "architectureImport-dev-MODEL",
                "architectureImport-dev-OPENAPI_SPEC",
                "architectureImport-dev-DATABASE_SCHEMA");
    }

    /**
     * A step is meant to report what went wrong rather than throw, so one that does is a defect in it - but it
     * must still not cost the steps after it their turn, and it must never reach a build.
     */
    @Test
    void importEnvironment_whenAStepThrows_thenTheOnesAfterItStillRun() {
        model.throwing = true;

        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(ranInOrder()).contains(ArchitectureImportKind.OPENAPI_SPEC,
                ArchitectureImportKind.DATABASE_SCHEMA);
    }

    /** An instance that does not get the lock does nothing: another one is importing into the same database. */
    @Test
    void importEnvironment_whenAnotherInstanceHoldsTheLock_thenNothingRuns() {
        locks = new RecordingLocks(false);

        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(ranInOrder()).isEmpty();
    }

    @Test
    void importWhatIsMissing_whenAKindHasNeverSucceeded_thenItIsImported() {
        jobOf(model, openApi, databaseSchema).importWhatIsMissing();

        assertThat(ranInOrder()).hasSize(3);
    }

    /**
     * The catch-up at startup is for what has never been imported. A kind that has succeeded before is left to
     * the schedule, or every rolling deployment would refetch every landscape.
     */
    @Test
    void importWhatIsMissing_whenAKindHasSucceededBefore_thenItIsLeftAlone() {
        imports.save(new ArchitectureImportState(ENVIRONMENT, ArchitectureImportKind.MODEL, null, null, true,
                1, Instant.now(), Instant.now(), ImportOutcome.REPLACED, null));

        jobOf(model, openApi, databaseSchema).importWhatIsMissing();

        assertThat(ranInOrder()).doesNotContain(ArchitectureImportKind.MODEL);
    }

    /**
     * Every deployment falls into an import. A stopping instance starts no step it cannot finish - it would
     * only be interrupted in it, and the interrupt is what used to be reported as a failure.
     */
    @Test
    void importEnvironment_whenTheInstanceIsStopping_thenNoStepIsStarted() {
        shutdown.stop();

        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(ranInOrder()).isEmpty();
    }

    /** The same for the catch-up at startup, which an instance stopped again mid-rollout runs into. */
    @Test
    void importWhatIsMissing_whenTheInstanceIsStopping_thenNoStepIsStarted() {
        shutdown.stop();

        jobOf(model, openApi, databaseSchema).importWhatIsMissing();

        assertThat(ranInOrder()).isEmpty();
    }

    /** A step already running is stopped between two requests, so the ones after it do not start either. */
    @Test
    void importEnvironment_whenTheInstanceStopsDuringAStep_thenTheStepsAfterItAreNotStarted() {
        model.stopping = shutdown;

        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(ranInOrder()).containsExactly(ArchitectureImportKind.MODEL);
    }

    /**
     * A step interrupted before it could stop by itself throws out of everything it touches at once. It is the
     * ordinary end of an import on a deployment, and nobody has to act on it - so it is reported at INFO and
     * not as the defect an unexpected failure is. <b>The level is the assertion</b>: an operator alarming on
     * ERROR would otherwise see one per deployment, for ever, with nothing to act on.
     */
    @Test
    void importEnvironment_whenAStepThrowsWhileTheInstanceIsStopping_thenItIsNotReportedAsAFailure() {
        model.throwing = true;
        model.stopping = shutdown;

        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(ranInOrder()).containsExactly(ArchitectureImportKind.MODEL);
        assertThat(logged.list)
                .extracting(ILoggingEvent::getLevel, ILoggingEvent::getFormattedMessage)
                .contains(tuple(Level.INFO, "The import of the MODEL of the environment dev was cut short: "
                                            + "this instance is stopping. What is stored goes on being "
                                            + "generated from, and the next schedule imports the rest."))
                .noneMatch(logLine -> logLine.toList().getFirst() == Level.ERROR);
    }

    /** And a step that throws while the instance is running is exactly what an operator has to hear about. */
    @Test
    void importEnvironment_whenAStepThrowsWhileTheInstanceIsRunning_thenItIsReportedAsAFailure() {
        model.throwing = true;

        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(logged.list)
                .filteredOn(event -> event.getLevel() == Level.ERROR)
                .extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly("The import of the MODEL of the environment dev failed unexpectedly. The "
                                 + "other kinds are imported all the same, and what is stored goes on being "
                                 + "generated from.");
    }

    /** The deadline a step is given ends with the instance, whatever budget is left on it. */
    @Test
    void importEnvironment_thenTheDeadlineOfAStepEndsWithTheInstance() {
        jobOf(model).importEnvironment(ENVIRONMENT);
        assertThat(model.deadline.hasExpired()).isFalse();

        shutdown.stop();

        assertThat(model.deadline.hasExpired()).isTrue();
        assertThat(model.deadline.isBecauseOfShutdown()).isTrue();
        assertThat(model.deadline.reason()).isEqualTo("this instance is stopping");
    }

    private ArchitectureImportJob jobOf(ArchitectureImportStep... steps) {
        return new ArchitectureImportJob(List.of(steps), new ConfiguredEnvironments(environments), imports, properties, locks,
                trigger, shutdown, documentationDeployments, clock);
    }

    /**
     * The deployment of what was documented is followed after every model import that succeeded - also one
     * that found the model unchanged, because documentation uploaded since may be awaiting a deployment that
     * is already in it.
     */
    @Test
    void importEnvironment_whenTheModelIsReplacedOrUnchanged_thenTheDocumentedDeploymentsAreFollowed() {
        jobOf(model, openApi).importEnvironment(ENVIRONMENT);
        model.outcome = ImportOutcome.UNCHANGED;
        jobOf(model, openApi).importEnvironment(ENVIRONMENT);

        verify(documentationDeployments, times(2)).followTheArchitectureOf(ENVIRONMENT);
    }

    /** A model that was not read whole is not the landscape, and nothing may be removed for missing from it. */
    @Test
    void importEnvironment_whenTheModelImportDidNotSucceed_thenTheDocumentedDeploymentsAreNotFollowed() {
        model.outcome = ImportOutcome.PARTIAL;
        jobOf(model).importEnvironment(ENVIRONMENT);
        model.outcome = ImportOutcome.FAILED;
        jobOf(model).importEnvironment(ENVIRONMENT);
        model.throwing = true;
        jobOf(model).importEnvironment(ENVIRONMENT);

        verifyNoInteractions(documentationDeployments);
    }

    /** The instance holding the lock imports the model, and follows it itself. */
    @Test
    void importEnvironment_whenAnotherInstanceImportsTheModel_thenThisOneDoesNotFollowIt() {
        locks = new RecordingLocks(false);

        jobOf(model).importEnvironment(ENVIRONMENT);

        verifyNoInteractions(documentationDeployments);
    }

    /** Following the deployments failing costs the steps after the model nothing. */
    @Test
    void importEnvironment_whenFollowingTheDeploymentsFails_thenTheOtherStepsStillRun() {
        doThrow(new IllegalStateException("database unavailable"))
                .when(documentationDeployments).followTheArchitectureOf(ENVIRONMENT);

        jobOf(model, openApi).importEnvironment(ENVIRONMENT);

        assertThat(ranInOrder()).containsExactly(ArchitectureImportKind.MODEL, ArchitectureImportKind.OPENAPI_SPEC);
    }

    /**
     * <b>The chain asks, and it asks once.</b> Every step of one environment stores into the same landscape a
     * page is written from, so one ask after all of them is what a build needs - and one ask, because fifty
     * parts asked for three times over is three passes over the same content.
     */
    @Test
    void importEnvironment_whenTheChainStoredSomething_thenTheDocumentationIsAskedForOnce() {
        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(trigger.asked).containsExactly(ENVIRONMENT);
    }

    /**
     * <b>The ask comes after the last step, not after the model.</b> A build asked for by the model step would
     * start while the artifacts of the same environment were still being fetched, and publish the landscape
     * beside the specifications and schemas of the run before it.
     */
    @Test
    void importEnvironment_thenTheDocumentationIsAskedForAfterEveryStepHasRun() {
        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(trigger.askedAfter)
                .describedAs("the kinds that had run when the documentation was asked for")
                .containsExactlyInAnyOrder(ArchitectureImportKind.MODEL, ArchitectureImportKind.OPENAPI_SPEC,
                        ArchitectureImportKind.DATABASE_SCHEMA);
    }

    /**
     * <b>An artifact that arrives while the landscape stands still is still published.</b> This is the case
     * the ask used to be blind to: the model is unchanged, so the model step returns early, while a database
     * schema whose first fetch failed is newly replicated. Nothing else would ask for it - a site an
     * architecture repository feeds is left out of the reconcile schedule - so the page saying the schema is
     * missing would stand until the landscape happened to move.
     */
    @Test
    void importEnvironment_whenOnlyADownstreamStepStored_thenTheDocumentationIsStillAskedFor() {
        model.outcome = ImportOutcome.UNCHANGED;
        openApi.outcome = ImportOutcome.UNCHANGED;
        databaseSchema.outcome = ImportOutcome.REPLACED;

        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(trigger.asked).containsExactly(ENVIRONMENT);
    }

    /** A run in which nothing moved asks for nothing: it is the common case, and the cheap one. */
    @Test
    void importEnvironment_whenNothingStored_thenNothingIsAskedFor() {
        model.outcome = ImportOutcome.UNCHANGED;
        openApi.outcome = ImportOutcome.UNCHANGED;
        databaseSchema.outcome = ImportOutcome.UNCHANGED;

        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(trigger.asked).isEmpty();
    }

    /**
     * <b>A partial run does not ask, whichever step reports it.</b> An artifact step reports {@code PARTIAL}
     * whenever any entry of its index could not be replicated, whether or not it stored the rest - so asking
     * on it would ask for every part of the site on every run for as long as one component's specification
     * stays unfetchable, an hourly content pass over the whole landscape that publishes nothing. The run in
     * which a failing fetch finally succeeds reports {@code REPLACED} and asks.
     */
    @Test
    void importEnvironment_whenAStepWasPartial_thenNothingIsAskedFor() {
        model.outcome = ImportOutcome.PARTIAL;
        openApi.outcome = ImportOutcome.PARTIAL;
        databaseSchema.outcome = ImportOutcome.UNCHANGED;

        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(trigger.asked).isEmpty();
    }

    /** A run that failed outright stored nothing, so a build must not be claimed after it. */
    @Test
    void importEnvironment_whenEveryStepFailed_thenNothingIsAskedFor() {
        model.outcome = ImportOutcome.FAILED;
        openApi.outcome = ImportOutcome.FAILED;
        databaseSchema.outcome = ImportOutcome.FAILED;

        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(trigger.asked).isEmpty();
    }

    /**
     * What the steps stored is stored. Asking is the last thing the chain does, so a trigger that throws costs
     * an hour - the next import asks again - and never the import.
     */
    @Test
    void importEnvironment_whenAskingFails_thenTheImportStillRan() {
        trigger.failing = true;

        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(ranInOrder()).containsExactly(ArchitectureImportKind.MODEL,
                ArchitectureImportKind.OPENAPI_SPEC, ArchitectureImportKind.DATABASE_SCHEMA);
        assertThat(logged.list)
                .extracting(ILoggingEvent::getLevel)
                .contains(Level.WARN);
    }

    /**
     * A stopping instance gives up the rest of the chain, and what the steps before it stored is asked for all
     * the same: the rest is the next schedule's, on whichever instance is left.
     */
    @Test
    void importEnvironment_whenTheInstanceStopsMidChain_thenWhatWasStoredIsStillAskedFor() {
        model.stopping = shutdown;

        jobOf(model, openApi, databaseSchema).importEnvironment(ENVIRONMENT);

        assertThat(trigger.asked).containsExactly(ENVIRONMENT);
    }

    /**
     * <b>The schedule fires on every instance.</b> The lock keeps two from running a step at once, but the
     * second ran it as soon as the first let go - every environment imported twice an hour.
     */
    @Test
    void importScheduledRound_whenAnotherInstanceAttemptedAStepSinceTheRoundFired_thenItIsNotRunAgain() {
        attempted(ArchitectureImportKind.MODEL, FIRED_AT.plusSeconds(90));

        jobOf(model, openApi).importScheduledRound(FIRED_AT);

        assertThat(ranInOrder()).containsExactly(ArchitectureImportKind.OPENAPI_SPEC);
    }

    /** An attempt of the round before is not this round's. */
    @Test
    void importScheduledRound_whenTheLastAttemptWasTheRoundBefore_thenTheStepRuns() {
        attempted(ArchitectureImportKind.MODEL, FIRED_AT.minusSeconds(3600 - 90));

        jobOf(model, openApi).importScheduledRound(FIRED_AT);

        assertThat(ranInOrder()).containsExactly(ArchitectureImportKind.MODEL, ArchitectureImportKind.OPENAPI_SPEC);
    }

    /** Another instance having done the whole environment is said once, at INFO. */
    @Test
    void importScheduledRound_whenAnotherInstanceDidTheWholeEnvironment_thenNothingRunsAndNothingIsAskedFor() {
        attempted(ArchitectureImportKind.MODEL, FIRED_AT.plusSeconds(90));
        attempted(ArchitectureImportKind.OPENAPI_SPEC, FIRED_AT.plusSeconds(120));

        jobOf(model, openApi).importScheduledRound(FIRED_AT);

        assertThat(ranInOrder()).isEmpty();
        assertThat(trigger.scoped).isEmpty();
        assertThat(logged.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.INFO);
            assertThat(event.getFormattedMessage()).contains("already imported in this round");
        });
    }

    /**
     * <b>Only what moved, and once.</b> The first round of the day asks for every part, so that a scope that
     * missed a page costs a day at most; the rounds after it ask for what the steps name.
     */
    @Test
    void importScheduledRound_thenTheFirstRoundOfTheDayAsksForEverythingAndTheNextOnesForWhatMoved() {
        model.scope = ImportScope.ofSystems(List.of("orders"));
        openApi.scope = ImportScope.ofSystems(List.of("shipping"));
        ArchitectureImportJob job = jobOf(model, openApi);

        job.importScheduledRound(FIRED_AT);
        job.importScheduledRound(FIRED_AT.plusSeconds(3600));

        assertThat(trigger.scoped).hasSize(2);
        assertThat(trigger.scoped.getFirst()).containsExactly(Map.entry(ENVIRONMENT, ImportScope.everything()));
        assertThat(trigger.scoped.get(1).get(ENVIRONMENT).systems()).containsExactlyInAnyOrder("orders", "shipping");
    }

    /**
     * <b>The full ask does not wait for a change.</b> It is what brings a new release's templates to the parts
     * nothing else asks for, so an environment in which nothing moves gets it all the same - and the rounds
     * after it ask for nothing.
     */
    @Test
    void importScheduledRound_whenNothingStored_thenOnlyTheFirstRoundOfTheDayAsksForEverything() {
        model.outcome = ImportOutcome.UNCHANGED;
        openApi.outcome = ImportOutcome.UNCHANGED;
        ArchitectureImportJob job = jobOf(model, openApi);

        job.importScheduledRound(FIRED_AT);
        clock.moveTo(FIRED_AT.plusSeconds(3600 + 5));
        job.importScheduledRound(FIRED_AT.plusSeconds(3600));

        assertThat(trigger.scoped).containsExactly(Map.of(ENVIRONMENT, ImportScope.everything()));
        assertThat(trigger.asked).isEmpty();
    }

    /**
     * <b>The round says why it asked for every part</b>: the daily ask is expected, a step naming the whole
     * environment hour after hour is what would undo the scoped asks.
     */
    @Test
    void importScheduledRound_whenAStepNamesTheWholeEnvironment_thenTheRoundSaysSo() {
        model.scope = ImportScope.everything();
        openApi.scope = ImportScope.ofSystems(List.of());
        ArchitectureImportJob job = jobOf(model, openApi);

        job.importScheduledRound(FIRED_AT);
        clock.moveTo(FIRED_AT.plusSeconds(3600 + 5));
        job.importScheduledRound(FIRED_AT.plusSeconds(3600));

        assertThat(logged.list).filteredOn(event -> event.getFormattedMessage().startsWith("The scheduled import"))
                .extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly(
                        "The scheduled import of the environments [dev] asked for 1 part(s) of the documentation "
                        + "to be built, every part of [dev] as it does once a day.",
                        "The scheduled import of the environments [dev] asked for 1 part(s) of the documentation "
                        + "to be built, every part of [dev] because a step named the whole environment.");
    }

    /**
     * <b>What the first environments stored is asked for even when a later one fails</b> in a way nothing in
     * the chain catches.
     */
    @Test
    void importScheduledRound_whenALaterEnvironmentThrows_thenTheEarlierOnesAreStillAskedFor() {
        environments = Set.of(ENVIRONMENT, OTHER_ENVIRONMENT);
        model.scope = ImportScope.ofSystems(List.of("orders"));
        model.erringIn = OTHER_ENVIRONMENT;
        openApi.scope = ImportScope.ofSystems(List.of());
        ArchitectureImportJob job = jobOf(model, openApi);

        assertThatThrownBy(() -> job.importScheduledRound(FIRED_AT)).isInstanceOf(AssertionError.class);

        assertThat(trigger.scoped).containsExactly(Map.of(ENVIRONMENT, ImportScope.everything()));
    }

    /** The next day, every part again. */
    @Test
    void importScheduledRound_whenTheDayChanged_thenEverythingIsAskedForAgain() {
        model.outcome = ImportOutcome.UNCHANGED;
        openApi.outcome = ImportOutcome.UNCHANGED;
        ArchitectureImportJob job = jobOf(model, openApi);
        Instant nextDay = FIRED_AT.plus(Duration.ofDays(1));

        job.importScheduledRound(FIRED_AT);
        clock.moveTo(nextDay.plusSeconds(5));
        job.importScheduledRound(nextDay);

        assertThat(trigger.scoped).containsExactly(Map.of(ENVIRONMENT, ImportScope.everything()),
                Map.of(ENVIRONMENT, ImportScope.everything()));
    }

    /**
     * <b>Per environment.</b> An environment another instance imported in a round is that instance's to ask
     * for. This one asks for every part of it in the first round in which it imports it itself, even when the
     * full ask of another environment was already made that day - a site may document only that one.
     */
    @Test
    void importScheduledRound_whenAnEnvironmentIsFirstImportedHereLaterInTheDay_thenItGetsItsOwnFullAsk() {
        environments = Set.of(ENVIRONMENT, OTHER_ENVIRONMENT);
        model.scope = ImportScope.ofSystems(List.of("orders"));
        openApi.scope = ImportScope.ofSystems(List.of());
        attempted(OTHER_ENVIRONMENT, ArchitectureImportKind.MODEL, FIRED_AT.plusSeconds(90));
        attempted(OTHER_ENVIRONMENT, ArchitectureImportKind.OPENAPI_SPEC, FIRED_AT.plusSeconds(120));
        ArchitectureImportJob job = jobOf(model, openApi);

        job.importScheduledRound(FIRED_AT);
        clock.moveTo(FIRED_AT.plusSeconds(3600 + 5));
        job.importScheduledRound(FIRED_AT.plusSeconds(3600));

        assertThat(trigger.scoped).hasSize(2);
        assertThat(trigger.scoped.getFirst()).containsExactly(Map.entry(ENVIRONMENT, ImportScope.everything()));
        assertThat(trigger.scoped.get(1)).containsOnlyKeys(ENVIRONMENT, OTHER_ENVIRONMENT);
        assertThat(trigger.scoped.get(1).get(OTHER_ENVIRONMENT)).isEqualTo(ImportScope.everything());
        assertThat(trigger.scoped.get(1).get(ENVIRONMENT).systems()).containsExactly("orders");
    }

    private void attempted(ArchitectureImportKind kind, Instant at) {
        attempted(ENVIRONMENT, kind, at);
    }

    private void attempted(String environment, ArchitectureImportKind kind, Instant at) {
        imports.save(new ArchitectureImportState(environment, kind, "hash", null, true, 1, at, at,
                ImportOutcome.UNCHANGED, null));
    }

    private List<ArchitectureImportKind> ranInOrder() {
        List<ArchitectureImportKind> ran = new ArrayList<>();
        for (RecordingStep step : List.of(model, openApi, databaseSchema)) {
            if (step.ranAt >= 0) {
                ran.add(step.kind());
            }
        }
        ran.sort((one, other) -> Integer.compare(stepOf(one).ranAt, stepOf(other).ranAt));
        return ran;
    }

    private RecordingStep stepOf(ArchitectureImportKind kind) {
        return switch (kind) {
            case MODEL -> model;
            case OPENAPI_SPEC -> openApi;
            case DATABASE_SCHEMA -> databaseSchema;
            // This test registers three steps and is about the order they run in, not about every kind there
            // is. A kind added later joins it by being registered here, not by being defaulted over.
            case MESSAGE_SCHEMA, FULL_REACTIONS ->
                    throw new IllegalArgumentException("This test registers no " + kind + ".");
        };
    }

    private static int runs;

    private static final class RecordingStep implements ArchitectureImportStep {

        private final ArchitectureImportKind kind;
        private int ranAt = -1;
        private boolean throwing;
        /** The environment in which the step fails with an error the job does not catch, or null. */
        private String erringIn;
        /** What this step reports. Replaced is the ordinary case, so it is the default. */
        private ImportOutcome outcome = ImportOutcome.REPLACED;
        /** Set to have the step stop the instance while it runs, as a deployment does. */
        private ArchitectureImportShutdown stopping;
        private Deadline deadline;
        /** What this step says it changed, or null for a step that cannot tell. */
        private ImportScope scope;

        private RecordingStep(ArchitectureImportKind kind) {
            this.kind = kind;
        }

        @Override
        public StepRun runReporting(String environment, Deadline deadline) {
            ImportOutcome reported = run(environment, deadline);
            return scope == null ? StepRun.of(reported) : new StepRun(reported, scope);
        }

        @Override
        public ArchitectureImportKind kind() {
            return kind;
        }

        @Override
        public ImportOutcome run(String environment, Deadline deadline) {
            ranAt = runs++;
            this.deadline = deadline;
            if (stopping != null) {
                stopping.stop();
            }
            if (throwing) {
                throw new IllegalStateException("A step that does not keep its contract.");
            }
            if (environment.equals(erringIn)) {
                throw new AssertionError("Something no import catches.");
            }
            return outcome;
        }
    }

    /**
     * What the chain asked for, kept rather than acted on. Which parts that is is
     * DocumentationBuildTriggerTest's business; what this class is about is <i>whether it asked, and when</i>.
     */
    private final class RecordingTrigger extends DocumentationBuildTrigger {

        private final List<String> asked = new ArrayList<>();
        private final List<Map<String, ImportScope>> scoped = new ArrayList<>();
        /** Which kinds had already run when the documentation was asked for - the order is the point. */
        private List<ArchitectureImportKind> askedAfter = new ArrayList<>();
        private boolean failing;

        private RecordingTrigger() {
            super(null, null, null, null, null, null, null, null, null);
        }

        @Override
        public int requestBecauseTheArchitectureWasImported(String environment) {
            if (failing) {
                throw new IllegalStateException("the database went away");
            }
            askedAfter = ranInOrder();
            asked.add(environment);
            return 1;
        }

        @Override
        public int requestBecauseTheArchitectureWasImported(Map<String, ImportScope> changed) {
            if (failing) {
                throw new IllegalStateException("the database went away");
            }
            scoped.add(Map.copyOf(changed));
            return changed.size();
        }
    }

    private static final class RecordingLocks implements ExclusiveWork {

        private final boolean granting;
        private final List<String> taken = new ArrayList<>();

        private RecordingLocks(boolean granting) {
            this.granting = granting;
        }

        @Override
        public <T> Optional<T> underLock(String name, Duration lease, Supplier<T> work) {
            taken.add(name);
            return granting ? Optional.ofNullable(work.get()) : Optional.empty();
        }
    }

    /** A clock a test moves on, so that one job sees the next round and the next day. */
    private static final class MovableClock extends Clock {

        private Instant now;

        private MovableClock(Instant now) {
            this.now = now;
        }

        private void moveTo(Instant later) {
            now = later;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private record ConfiguredEnvironments(Set<String> environments) implements ArchitectureModelUpstream {

        @Override
        public Optional<String> urlOf(String environment) {
            return Optional.of("https://archrepo.example.org");
        }

        @Override
        public List<String> systemNames(String environment) {
            return List.of();
        }

        @Override
        public Optional<SystemTopology> topology(String environment, String system) {
            return Optional.empty();
        }

        @Override
        public Optional<List<DocumentedMessage>> messages(String environment, String system) {
            return Optional.empty();
        }
    }

    private static final class InMemoryImports implements ArchitectureImportRepository {

        private final Map<String, ArchitectureImportState> states = new LinkedHashMap<>();

        @Override
        public ArchitectureImportState state(String environment, ArchitectureImportKind kind) {
            return states.getOrDefault(environment + kind, ArchitectureImportState.none(environment, kind));
        }

        @Override
        public List<ArchitectureImportState> states() {
            return List.copyOf(states.values());
        }

        @Override
        public void save(ArchitectureImportState state) {
            states.put(state.environment() + state.kind(), state);
        }
    }
}
