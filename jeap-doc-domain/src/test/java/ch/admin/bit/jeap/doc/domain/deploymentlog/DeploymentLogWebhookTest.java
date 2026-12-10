package ch.admin.bit.jeap.doc.domain.deploymentlog;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeploymentLogWebhookTest {

    private DeploymentLogImportPickup pickup;
    private DeploymentLogWebhook webhook;

    @BeforeEach
    void setUp() {
        pickup = mock(DeploymentLogImportPickup.class);
        when(pickup.whenNotifiedByWebhook(any())).thenReturn(true);
        webhook = new DeploymentLogWebhook(pickup, Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void notifyOf_thenWhatTheCallNamesIsAskedFor() {
        assertThat(webhook.notifyOf(finished("e1"))).isTrue();

        verify(pickup).whenNotifiedByWebhook(finished("e1").scope());
    }

    /** Where the webhook-to-publication metric starts: when this instance received the call. */
    @Test
    void notifyOf_thenTheScopeCarriesWhenTheCallWasReceived() {
        webhook.notifyOf(finished("e1"));

        verify(pickup).whenNotifiedByWebhook(argThat(scope ->
                scope.orElseThrow().notifiedAt().equals(Instant.parse("2026-12-10T10:00:00Z"))));
    }

    @Test
    void notifyOf_whenTheEventIdWasAcceptedBefore_thenTheCallIsDropped() {
        webhook.notifyOf(finished("e1"));

        assertThat(webhook.notifyOf(finished("e1"))).isFalse();

        verify(pickup, times(1)).whenNotifiedByWebhook(any());
    }

    /** An event this instance could not take is not remembered, so a redelivery is imported. */
    @Test
    void notifyOf_whenTheInstanceIsStopping_thenTheEventIdIsNotRemembered() {
        when(pickup.whenNotifiedByWebhook(any())).thenReturn(false).thenReturn(true);

        webhook.notifyOf(finished("e1"));
        assertThat(webhook.notifyOf(finished("e1"))).isTrue();

        verify(pickup, times(2)).whenNotifiedByWebhook(any());
    }

    @Test
    void notifyOf_whileTheFirstDeliveryIsQueuing_thenTheDuplicateIsSkipped() throws Exception {
        CountDownLatch queuing = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        when(pickup.whenNotifiedByWebhook(any())).thenAnswer(invocation -> {
            queuing.countDown();
            return finish.await(5, TimeUnit.SECONDS);
        });
        try (var executor = Executors.newSingleThreadExecutor()) {
            var first = executor.submit(() -> webhook.notifyOf(finished("e1")));
            try {
                assertThat(queuing.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(webhook.notifyOf(finished("e1"))).isFalse();
            } finally {
                finish.countDown();
            }
            assertThat(first.get(5, TimeUnit.SECONDS)).isTrue();
        }
        verify(pickup).whenNotifiedByWebhook(any());
    }

    @Test
    void notifyOf_whenQueuingThrows_thenRedeliveryCanQueueTheImport() {
        when(pickup.whenNotifiedByWebhook(any())).thenThrow(new IllegalStateException()).thenReturn(true);

        assertThatIllegalStateException().isThrownBy(() -> webhook.notifyOf(finished("e1")));
        assertThat(webhook.notifyOf(finished("e1"))).isTrue();
        verify(pickup, times(2)).whenNotifiedByWebhook(any());
    }

    @Test
    void notifyOf_whenTheCallCannotBeMapped_thenAFullImportIsAskedFor() {
        webhook.notifyOf(new DeploymentLogNotification("e2", "something-else", null, null, null, null, null, null,
                null, false));

        verify(pickup).whenNotifiedByWebhook(Optional.empty());
    }

    private static DeploymentLogNotification finished(String eventId) {
        return new DeploymentLogNotification(eventId, "deployment-finished", "orders-prod-1", "\"sha256:1\"",
                "2026-12-10", "orders", "orders-service", "PROD", List.of("ORD-1"), true);
    }
}
