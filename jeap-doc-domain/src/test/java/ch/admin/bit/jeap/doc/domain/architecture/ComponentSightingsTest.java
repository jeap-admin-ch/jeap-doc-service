package ch.admin.bit.jeap.doc.domain.architecture;

import ch.admin.bit.jeap.doc.domain.DisplayTime;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.architecture.ComponentSightings.Sighting;
import ch.admin.bit.jeap.doc.domain.port.DisplayReads;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ComponentSightingsTest {

    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");

    private final DisplayReads reads = mock(DisplayReads.class);
    private final ComponentSightings sightings = new ComponentSightings(reads,
            new DocumentationSites(new SiteProperties()), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void ofSystem_thenEachComponentWithTheTimeAsAPagePrintsIt_andWhetherItIsStaleNow() {
        ZonedDateTime recently = ZonedDateTime.of(2026, 12, 21, 6, 5, 8, 0, ZoneId.of("Europe/Zurich"));
        ZonedDateTime longAgo = NOW.minus(DocumentedComponent.STALE_AFTER).minusSeconds(1).atZone(ZoneOffset.UTC);
        when(reads.sightingsOf("prod", "Orders")).thenReturn(List.of(
                new ComponentSighting("orders-batch", null),
                new ComponentSighting("orders-service", recently),
                new ComponentSighting("orders-ui", longAgo)));

        assertThat(sightings.ofSystem("prod", "Orders")).hasValueSatisfying(found -> {
            assertThat(found.system()).isEqualTo("Orders");
            assertThat(found.environment()).isEqualTo("prod");
            assertThat(found.components()).containsExactly(
                    new Sighting("orders-batch", null, null, false),
                    new Sighting("orders-service", recently.toInstant(), DisplayTime.of(recently), false),
                    new Sighting("orders-ui", longAgo.toInstant(), DisplayTime.of(longAgo), true));
        });
    }

    @Test
    void ofSystem_whenTheEnvironmentHasNoSuchSystem_thenEmpty() {
        when(reads.sightingsOf("prod", "unknown")).thenReturn(List.of());

        assertThat(sightings.ofSystem("prod", "unknown")).isEmpty();
    }

    @Test
    void ofSystem_whenNothingIsNamed_thenEmptyWithoutAsking() {
        assertThat(sightings.ofSystem(null, "Orders")).isEmpty();
        assertThat(sightings.ofSystem("prod", " ")).isEmpty();
        verifyNoInteractions(reads);
    }

    /** An environment no site documents is not answered: the endpoint shows only what the open sites show. */
    @Test
    void ofSystem_whenNoSiteDocumentsTheEnvironment_thenEmpty() {
        when(reads.sightingsOf("hidden", "Orders")).thenReturn(List.of(
                new ComponentSighting("orders-scs", NOW.atZone(ZoneOffset.UTC))));

        assertThat(sightings.ofSystem("hidden", "Orders")).isEmpty();
    }
}
