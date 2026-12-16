package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The parts of a pass share one plan, until a deployment-log import ends or the plan has grown too old. */
class DeploymentLogPlansTest {

    private static final Instant NOW = Instant.parse("2026-12-16T10:00:00Z");

    private final DeploymentLogPages pages = mock(DeploymentLogPages.class);
    private final InMemoryImports imports = new InMemoryImports();
    private final AtomicInteger computed = new AtomicInteger();
    private final DeploymentLogPlans plans = new DeploymentLogPlans(pages, imports);

    DeploymentLogPlansTest() {
        when(pages.plan(any())).thenAnswer(invocation -> {
            computed.incrementAndGet();
            return planAt(invocation.getArgument(0));
        });
    }

    @Test
    void plan_whileNoImportEnded_thenTheOneComputedFirstForEveryPart() {
        imports.ended(DeploymentLogImportRun.HOURLY, NOW.minusSeconds(600));
        DeploymentLogSitePlan first = plans.plan(NOW);

        assertThat(plans.plan(NOW.plusSeconds(30))).isSameAs(first);
        assertThat(plans.plan(NOW.plus(DeploymentLogPlans.MAX_AGE))).isSameAs(first);
        assertThat(computed).hasValue(1);
    }

    /** Whichever run it was: a scoped import after a webhook call, the hourly or the full one. */
    @Test
    void plan_whenAnImportEnded_thenANewOneAsOfTheBuildsTime() {
        DeploymentLogSitePlan first = plans.plan(NOW);
        for (DeploymentLogImportRun run : DeploymentLogImportRun.values()) {
            imports.ended(run, NOW.plusSeconds(10));

            DeploymentLogSitePlan next = plans.plan(NOW.plusSeconds(20));

            assertThat(next).describedAs(run.name()).isNotSameAs(first);
            assertThat(next.generatedAt()).isEqualTo(NOW.plusSeconds(20));
            assertThat(plans.plan(NOW.plusSeconds(25))).describedAs(run.name()).isSameAs(next);
            first = next;
        }
        assertThat(computed).hasValue(1 + DeploymentLogImportRun.values().length);
    }

    /**
     * Another instance imported, and its clock is behind this one's: the plan is computed again all the same,
     * because what decides is that the import's end changed, not when it was.
     */
    @Test
    void plan_whenAnImportEndedAtATimeBeforeThePlan_thenANewOneAllTheSame() {
        DeploymentLogSitePlan first = plans.plan(NOW);
        imports.ended(DeploymentLogImportRun.SCOPED, NOW.minusSeconds(5));

        assertThat(plans.plan(NOW.plusSeconds(20))).isNotSameAs(first);
    }

    /** The periods are counted back from the plan's time, so a plan is not reused for longer than the bound. */
    @Test
    void plan_whenThePlanIsOlderThanTheBound_thenANewOne() {
        DeploymentLogSitePlan first = plans.plan(NOW);

        DeploymentLogSitePlan later = plans.plan(NOW.plus(DeploymentLogPlans.MAX_AGE).plusSeconds(1));

        assertThat(later).isNotSameAs(first);
        assertThat(plans.plan(NOW.minusSeconds(1))).describedAs("a clock set back").isNotSameAs(later);
    }

    /** Parts built in parallel wait for the plan being computed instead of computing the same one again. */
    @Test
    void plan_forPartsBuiltInParallel_thenComputedOnce() throws Exception {
        CountDownLatch computing = new CountDownLatch(1);
        CountDownLatch others = new CountDownLatch(1);
        doAnswer(invocation -> {
            computed.incrementAndGet();
            computing.countDown();
            others.await(5, TimeUnit.SECONDS);
            return planAt(invocation.getArgument(0));
        }).when(pages).plan(any());
        try (ExecutorService slots = Executors.newFixedThreadPool(4)) {
            Future<DeploymentLogSitePlan> first = slots.submit(() -> plans.plan(NOW));
            computing.await(5, TimeUnit.SECONDS);
            List<Future<DeploymentLogSitePlan>> rest = List.of(slots.submit(() -> plans.plan(NOW)),
                    slots.submit(() -> plans.plan(NOW)), slots.submit(() -> plans.plan(NOW)));
            others.countDown();

            for (Future<DeploymentLogSitePlan> part : rest) {
                assertThat(part.get(5, TimeUnit.SECONDS)).isSameAs(first.get(5, TimeUnit.SECONDS));
            }
        }
        assertThat(computed).hasValue(1);
    }

    private static DeploymentLogSitePlan planAt(Instant generatedAt) {
        return new DeploymentLogSitePlan(generatedAt, generatedAt.minusSeconds(86_400),
                new DeploymentLogEnvironments(List.of(), null, null), Map.of(), List.of(), List.of(), Map.of());
    }

    private static final class InMemoryImports implements DeploymentLogImportRepository {

        private final Map<DeploymentLogImportRun, DeploymentLogImportState> states =
                new EnumMap<>(DeploymentLogImportRun.class);

        void ended(DeploymentLogImportRun run, Instant at) {
            save(state(run).finished(0, at, DeploymentLogImportOutcome.CHANGED, true, null));
        }

        @Override
        public synchronized DeploymentLogImportState state(DeploymentLogImportRun run) {
            return states.getOrDefault(run, DeploymentLogImportState.none(run));
        }

        @Override
        public synchronized void save(DeploymentLogImportState state) {
            states.put(state.run(), state);
        }
    }
}
