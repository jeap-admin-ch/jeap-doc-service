package ch.admin.bit.jeap.doc.domain.deploymentlog;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * What starts a deployment-log import on this instance: calls that arrive while one runs are merged into one
 * scope, and a scoped import another instance's lock kept from running keeps its scope until it runs.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DeploymentLogImportPickupTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

    @Mock
    private DeploymentLogImportJob job;

    private DeploymentLogImportPickup pickup;

    @BeforeEach
    void setUp() {
        doReturn(true).when(job).importScoped(any());
        doReturn(true).when(job).importHourly();
        doReturn(true).when(job).importFull();
        pickup = startedPickup(Duration.ofMillis(50));
    }

    @AfterEach
    void tearDown() {
        pickup.stop();
    }

    @Test
    void whenNotifiedByWebhook_thenTheScopedImportRuns() {
        pickup.whenNotifiedByWebhook(Optional.of(scope("a", "orders")));

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> verify(job).importScoped(any()));
        verify(job, never()).importHourly();
        verify(job, never()).importFull();
    }

    /** A call that cannot be mapped names nothing to read, so everything is reconciled. */
    @Test
    void whenNotifiedByWebhook_whenTheCallCannotBeMapped_thenTheFullImportRetriesOnContention() {
        doReturn(false).doReturn(true).when(job).importFull();
        pickup.whenNotifiedByWebhook(Optional.empty());

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> verify(job, times(2)).importFull());
    }

    @Test
    void whenAskedForAFullImport_thenTheFullImportRetriesOnContention() {
        doReturn(false).doReturn(true).when(job).importFull();
        assertThat(pickup.whenAskedForAFullImport()).isTrue();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> verify(job, times(2)).importFull());
        verify(job, never()).importHourly();
    }

    @Test
    void whenAskedForAFullImport_whenStopping_thenItIsRefused() {
        pickup.stop();

        assertThat(pickup.whenAskedForAFullImport()).isFalse();
    }

    @Test
    void whenNotifiedWhileAnImportIsRunning_thenTheCallsAreReadInOneMoreImportOfTheirUnion() throws Exception {
        CountDownLatch inTheFirstImport = new CountDownLatch(1);
        CountDownLatch letTheFirstFinish = new CountDownLatch(1);
        AtomicInteger runs = new AtomicInteger();
        doAnswer(invocation -> {
            if (runs.incrementAndGet() == 1) {
                inTheFirstImport.countDown();
                letTheFirstFinish.await(5, TimeUnit.SECONDS);
            }
            return true;
        }).when(job).importScoped(any());

        pickup.whenNotifiedByWebhook(Optional.of(scope("a", "orders")));
        assertThat(inTheFirstImport.await(5, TimeUnit.SECONDS)).isTrue();
        pickup.whenNotifiedByWebhook(Optional.of(scope("b", "shipping")));
        pickup.whenNotifiedByWebhook(Optional.of(scope("c", "billing")));
        letTheFirstFinish.countDown();

        await().atMost(Duration.ofSeconds(5)).until(() -> runs.get() == 2);
        ArgumentCaptor<DeploymentLogImportScope> scopes = ArgumentCaptor.forClass(DeploymentLogImportScope.class);
        verify(job, times(2)).importScoped(scopes.capture());
        assertThat(scopes.getAllValues().get(1).versionFlowSystems()).containsExactly("billing", "shipping");
    }

    @Test
    void whenNotifiedByWebhook_whenAnotherInstanceHoldsTheLock_thenTheScopeIsReadOnceItRuns() {
        doReturn(false).doReturn(true).when(job).importScoped(any());

        pickup.whenNotifiedByWebhook(Optional.of(scope("a", "orders")));

        ArgumentCaptor<DeploymentLogImportScope> scopes = ArgumentCaptor.forClass(DeploymentLogImportScope.class);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> verify(job, times(2)).importScoped(scopes.capture()));
        assertThat(scopes.getAllValues().get(1).versionFlowSystems()).containsExactly("orders");
    }

    /** Every instance's schedule fires at once, and one of them importing is enough. */
    @Test
    void pollHourly_whenAnotherInstanceHoldsTheLock_thenItIsNotTriedAgain() {
        doReturn(false).when(job).importHourly();

        pickup.pollHourly();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> verify(job).importHourly());
        await().during(Duration.ofMillis(300)).atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> verify(job, times(1)).importHourly());
    }

    @Test
    void pollFull_whenAnotherInstanceHoldsTheLock_thenItIsNotTriedAgain() {
        doReturn(false).when(job).importFull();

        pickup.pollFull();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> verify(job).importFull());
        await().during(Duration.ofMillis(300)).atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> verify(job, times(1)).importFull());
    }

    /** The full run covers what the hourly one would read, so both asked at once run the full one only. */
    @Test
    void whenTheHourlyAndTheFullImportAreAskedForTogether_thenOnlyTheFullOneRuns() throws Exception {
        CountDownLatch inTheFirstImport = new CountDownLatch(1);
        CountDownLatch letTheFirstFinish = new CountDownLatch(1);
        doAnswer(invocation -> {
            inTheFirstImport.countDown();
            letTheFirstFinish.await(5, TimeUnit.SECONDS);
            return true;
        }).when(job).importScoped(any());
        pickup.whenNotifiedByWebhook(Optional.of(scope("a", "orders")));
        assertThat(inTheFirstImport.await(5, TimeUnit.SECONDS)).isTrue();

        pickup.pollHourly();
        pickup.pollFull();
        letTheFirstFinish.countDown();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> verify(job).importFull());
        verify(job, never()).importHourly();
    }

    @Test
    void whenNotifiedByWebhook_beforeTheStart_thenTheImportRunsOnStart() {
        pickup.stop();
        pickup = new DeploymentLogImportPickup(job, Duration.ofMillis(50));

        assertThat(pickup.whenNotifiedByWebhook(Optional.of(scope("a", "orders")))).isTrue();
        verify(job, never()).importScoped(any());
        pickup.start();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> verify(job).importScoped(any()));
    }

    @Test
    void whenNotifiedByWebhook_whenTheInstanceIsStopping_thenNoImportRuns() {
        pickup.stop();

        assertThat(pickup.whenNotifiedByWebhook(Optional.of(scope("a", "orders")))).isFalse();
        await().during(Duration.ofMillis(200)).atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> verify(job, never()).importScoped(any()));
    }

    @Test
    void whenTheScopedImportThrows_thenTheHourlyStillRunsAndTheScopeIsRetriedWithNewNotices() {
        pickup.stop();
        Duration delay = Duration.ofMillis(200);
        pickup = new DeploymentLogImportPickup(job, delay);
        DeploymentLogImportScope first = scope("a", "orders");
        DeploymentLogImportScope second = scope("b", "shipping");
        AtomicLong failedAt = new AtomicLong();
        AtomicLong waited = new AtomicLong();
        doAnswer(invocation -> {
            pickup.whenNotifiedByWebhook(Optional.of(second));
            failedAt.set(System.nanoTime());
            throw new IllegalStateException("cannot acquire the lock");
        }).doAnswer(invocation -> {
            waited.set(System.nanoTime() - failedAt.get());
            return true;
        }).when(job).importScoped(any());

        pickup.whenNotifiedByWebhook(Optional.of(first));
        pickup.pollHourly();
        pickup.start();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            InOrder calls = inOrder(job);
            calls.verify(job).importScoped(first);
            calls.verify(job).importHourly();
            calls.verify(job).importScoped(first.merge(second));
            assertThat(waited.get()).isGreaterThanOrEqualTo(delay.toNanos());
        });
    }

    @Test
    void whenTheRequestedFullImportThrows_thenAContendedRetryStillKeepsTheOperatorRequest() {
        doThrow(new IllegalStateException("cannot acquire the lock")).doReturn(false).doReturn(true)
                .when(job).importFull();

        pickup.whenAskedForAFullImport();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> verify(job, times(3)).importFull());
    }

    private DeploymentLogImportPickup startedPickup(Duration retryDelay) {
        DeploymentLogImportPickup started = new DeploymentLogImportPickup(job, retryDelay);
        started.start();
        return started;
    }

    private static DeploymentLogImportScope scope(String externalId, String system) {
        return DeploymentLogImportScope.of(new DeploymentLogImportScope.DeploymentNotice(externalId, null, DAY),
                system, false, Set.of());
    }
}
