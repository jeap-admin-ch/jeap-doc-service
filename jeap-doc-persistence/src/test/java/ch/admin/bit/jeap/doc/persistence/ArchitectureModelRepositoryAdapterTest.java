package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.architecture.DocumentedMessage;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureArtifactRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * How the adapter reads rows it did not write itself. The statements, the snapshot and the replacement are
 * {@code ArchitectureModelRepositoryAdapterIT}.
 */
class ArchitectureModelRepositoryAdapterTest {

    private final ArchitectureSystemJpaRepository systems = mock(ArchitectureSystemJpaRepository.class);
    private final ArchitectureMessageJpaRepository messages = mock(ArchitectureMessageJpaRepository.class);
    private final ArchitectureModelRepositoryAdapter adapter = new ArchitectureModelRepositoryAdapter(
            mock(ArchitectureTeamJpaRepository.class), systems, mock(ArchitectureSystemAliasJpaRepository.class),
            mock(ArchitectureComponentJpaRepository.class), mock(ArchitectureRestApiJpaRepository.class),
            mock(ArchitectureRelationJpaRepository.class), messages,
            mock(ArchitectureMessageVersionJpaRepository.class), mock(ArchitectureMessageContractJpaRepository.class),
            mock(ArchitectureMessageContractVersionJpaRepository.class), mock(ArchitectureArtifactRepository.class));

    /**
     * The rows written before the slug column existed have none. They are gone with the first import after
     * the deployment, and until then the reader derives the slug from the name rather than failing the build.
     */
    @ParameterizedTest
    @CsvSource({
            "orders-paid,                    orders-paid",
            ",                               orders-payment-accepted-event"})
    void read_thenAMessageCarriesItsStoredSlugOrOneDerivedFromItsName(String storedSlug, String expected) {
        ArchitectureSystemEntity system = new ArchitectureSystemEntity();
        system.setId(1L);
        system.setName("Orders");
        system.setSlug("orders");
        system.setImportedAt(Instant.parse("2026-08-28T08:00:11Z"));
        ArchitectureMessageEntity message = new ArchitectureMessageEntity();
        message.setId(2L);
        message.setSystemId(1L);
        message.setName("OrdersPaymentAcceptedEvent");
        message.setSlug(storedSlug);
        message.setKind("EVENT");
        when(systems.findByEnvironmentOrderBySlug("pre-slug")).thenReturn(List.of(system));
        when(messages.findBySystemIdInOrderByOrdinal(any())).thenReturn(List.of(message));

        assertThat(adapter.read("pre-slug").model().systems()).singleElement()
                .satisfies(read -> assertThat(read.messages()).extracting(DocumentedMessage::slug)
                        .containsExactly(expected));
    }
}
