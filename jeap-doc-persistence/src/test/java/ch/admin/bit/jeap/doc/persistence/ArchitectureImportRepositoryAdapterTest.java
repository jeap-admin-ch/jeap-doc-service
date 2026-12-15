package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportKind;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportState;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ImportOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * How the adapter reads the state rows. That every field survives the round trip through the database is
 * {@code ArchitectureImportRepositoryAdapterIT}.
 */
class ArchitectureImportRepositoryAdapterTest {

    private static final Instant ATTEMPTED_AT = Instant.parse("2026-08-28T08:00:11Z");
    private static final Instant SUCCEEDED_AT = Instant.parse("2026-08-28T08:00:19Z");

    private final ArchitectureImportJpaRepository rows = mock(ArchitectureImportJpaRepository.class);
    private final ArchitectureImportRepositoryAdapter adapter = new ArchitectureImportRepositoryAdapter(rows);

    @Test
    void state_whenNothingWasEverImported_thenTheStateOfSomethingThatNeverRan() {
        when(rows.findByEnvironmentAndKind("never-run", "MODEL")).thenReturn(Optional.empty());

        assertThat(adapter.state("never-run", ArchitectureImportKind.MODEL))
                .isEqualTo(ArchitectureImportState.none("never-run", ArchitectureImportKind.MODEL));
    }

    /**
     * A row of a kind this version has no constant for is left out rather than thrown over.
     * <p>
     * The only caller of {@code states()} binds the staleness gauges while the context refreshes, so an
     * exception here is an <b>instance that does not start</b> - which is what a rollback from a version that
     * added an import kind would have caused.
     */
    @Test
    void states_whenARowIsOfAKindThisVersionDoesNotKnow_thenTheOtherRowsAreStillRead() {
        when(rows.findAll()).thenReturn(List.of(
                entity("from-a-newer-version", "REACTIONS", "REPLACED"),
                entity("of-this-version", "MODEL", "REPLACED")));

        assertThat(adapter.states()).extracting(ArchitectureImportState::environment)
                .containsExactly("of-this-version");
    }

    /**
     * An outcome a newer version wrote reads as none rather than failing the row: what an operator loses by it
     * is one word, and what they would lose by an exception is the whole state of that environment - including
     * the timestamps the staleness alarm is read from.
     */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {
            "RETICULATED, none",
            "none,        none",
            "PARTIAL,     PARTIAL"})
    void state_thenTheStoredOutcomeIsReadUnlessThisVersionDoesNotKnowIt(String stored, ImportOutcome expected) {
        when(rows.findByEnvironmentAndKind("outcomes", "MODEL"))
                .thenReturn(Optional.of(entity("outcomes", "MODEL", stored)));

        ArchitectureImportState state = adapter.state("outcomes", ArchitectureImportKind.MODEL);

        assertThat(state.lastOutcome()).isEqualTo(expected);
        assertThat(state.contentHash()).isEqualTo("hash");
        assertThat(state.lastSuccessAt()).isEqualTo(SUCCEEDED_AT);
        assertThat(state.itemCount()).isEqualTo(7);
    }

    @Test
    void save_whenTheKindWasImportedBefore_thenItsRowIsUpdatedRatherThanASecondOneAdded() {
        ArchitectureImportEntity existing = entity("updated", "MODEL", "REPLACED");
        when(rows.findByEnvironmentAndKind("updated", "MODEL")).thenReturn(Optional.of(existing));

        adapter.save(new ArchitectureImportState("updated", ArchitectureImportKind.MODEL, "second", null, true,
                2, SUCCEEDED_AT, SUCCEEDED_AT, null, null));

        verify(rows).save(existing);
        assertThat(existing.getContentHash()).isEqualTo("second");
        assertThat(existing.getLastOutcome()).isNull();
    }

    private static ArchitectureImportEntity entity(String environment, String kind, String outcome) {
        ArchitectureImportEntity entity = new ArchitectureImportEntity();
        entity.setEnvironment(environment);
        entity.setKind(kind);
        entity.setContentHash("hash");
        entity.setComplete(true);
        entity.setItemCount(7);
        entity.setLastAttemptAt(ATTEMPTED_AT);
        entity.setLastSuccessAt(SUCCEEDED_AT);
        entity.setLastOutcome(outcome);
        return entity;
    }
}
