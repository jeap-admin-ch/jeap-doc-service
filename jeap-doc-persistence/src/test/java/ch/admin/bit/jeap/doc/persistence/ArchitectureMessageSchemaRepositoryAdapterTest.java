package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.architecture.MessageSchema;
import ch.admin.bit.jeap.doc.domain.architecture.MessageVersionSchemas;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * How a version is mapped onto its row and back. The lookups, the folding and the index are
 * {@code ArchitectureMessageSchemaRepositoryAdapterIT}.
 */
class ArchitectureMessageSchemaRepositoryAdapterTest {

    private static final Instant REPLICATED_AT = Instant.parse("2026-09-03T08:00:11Z");

    private final ArchitectureMessageSchemaJpaRepository rows = mock(ArchitectureMessageSchemaJpaRepository.class);
    private final ArchitectureMessageSchemaRepositoryAdapter adapter =
            new ArchitectureMessageSchemaRepositoryAdapter(rows);

    /**
     * A replacement of a row whose key schema the upstream has since dropped clears those columns rather than
     * keeping the old ones, and a side the row does not carry reads back as absent rather than as an empty
     * schema - the page asks whether there is a key schema, and an empty one would answer yes.
     */
    @Test
    void store_whenTheKeySchemaIsNoLongerServed_thenItsColumnsAreClearedAndItReadsBackAsAbsent() {
        ArchitectureMessageSchemaEntity stored = new ArchitectureMessageSchemaEntity();
        stored.setKeySchemaName("Key.avdl");
        stored.setKeySchemaUrl("https://registry/key.avdl");
        stored.setKeySchema("string orderId;");
        when(rows.findOne("twice", "orders", "OrdersPaidEvent", "2.0.0")).thenReturn(Optional.of(stored));
        MessageSchema value = new MessageSchema("Value.avdl", "https://registry/v2.avdl", "string later;");

        adapter.store(new MessageVersionSchemas("twice", "orders", "OrdersPaidEvent", "2.0.0", "FORWARD",
                "1.0.0", null, value, "\"sha256:second\"", REPLICATED_AT));

        verify(rows).save(stored);
        assertThat(stored.getKeySchemaName()).isNull();
        assertThat(stored.getKeySchemaUrl()).isNull();
        assertThat(stored.getKeySchema()).isNull();

        when(rows.findAllOfSystem("twice", "orders")).thenReturn(List.of(stored));
        assertThat(adapter.findAll("twice", "orders")).singleElement().satisfies(version -> {
            assertThat(version.key()).isNull();
            assertThat(version.value()).isEqualTo(value);
            assertThat(version.compatibilityMode()).isEqualTo("FORWARD");
        });
    }
}
