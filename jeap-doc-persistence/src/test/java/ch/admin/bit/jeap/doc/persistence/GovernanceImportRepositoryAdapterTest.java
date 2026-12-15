package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.governance.GovernanceImportOutcome;
import ch.admin.bit.jeap.doc.domain.governance.GovernanceImportState;
import ch.admin.bit.jeap.doc.domain.governance.GovernanceResourceKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * How the adapter reads the state rows. That every field survives the round trip through the database is
 * {@code GovernanceImportRepositoryAdapterIT}.
 */
class GovernanceImportRepositoryAdapterTest {

    private static final Instant ATTEMPTED_AT = Instant.parse("2026-11-03T10:45:11Z");
    private static final Instant SUCCEEDED_AT = Instant.parse("2026-11-03T10:45:19Z");

    private final GovernanceImportJpaRepository rows = mock(GovernanceImportJpaRepository.class);
    private final GovernanceImportRepositoryAdapter adapter = new GovernanceImportRepositoryAdapter(rows);

    @Test
    void state_whenNothingWasEverImported_thenTheStateOfSomethingThatNeverRan() {
        when(rows.findById("SYSTEM")).thenReturn(Optional.empty());

        assertThat(adapter.state(GovernanceResourceKind.SYSTEM))
                .isEqualTo(GovernanceImportState.none(GovernanceResourceKind.SYSTEM));
    }

    /**
     * An outcome a newer version wrote reads as none rather than failing the row: what an operator loses by it
     * is one word, and what they would lose by an exception is the whole state of that kind - including the
     * timestamps the staleness alarm is read from.
     */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {
            "RETICULATED, none",
            "none,        none",
            "CHANGED,     CHANGED"})
    void state_thenTheStoredOutcomeIsReadUnlessThisVersionDoesNotKnowIt(String stored,
                                                                        GovernanceImportOutcome expected) {
        when(rows.findById("RULE")).thenReturn(Optional.of(entity("RULE", stored)));

        GovernanceImportState state = adapter.state(GovernanceResourceKind.RULE);

        assertThat(state.lastOutcome()).isEqualTo(expected);
        assertThat(state.indexEtag()).isEqualTo("an-etag");
        assertThat(state.lastSuccessAt()).isEqualTo(SUCCEEDED_AT);
        assertThat(state.itemCount()).isEqualTo(7);
    }

    @Test
    void save_whenTheKindWasImportedBefore_thenItsRowIsUpdatedRatherThanASecondOneAdded() {
        GovernanceImportEntity existing = entity("SYSTEM", "CHANGED");
        when(rows.findById("SYSTEM")).thenReturn(Optional.of(existing));

        adapter.save(new GovernanceImportState(GovernanceResourceKind.SYSTEM, "\"systems-index-2\"", true, 2,
                SUCCEEDED_AT, SUCCEEDED_AT, null, null));

        verify(rows).save(existing);
        assertThat(existing.getIndexEtag()).isEqualTo("\"systems-index-2\"");
        assertThat(existing.getLastOutcome()).isNull();
    }

    private static GovernanceImportEntity entity(String kind, String outcome) {
        GovernanceImportEntity entity = new GovernanceImportEntity();
        entity.setKind(kind);
        entity.setIndexEtag("an-etag");
        entity.setComplete(true);
        entity.setItemCount(7);
        entity.setLastAttemptAt(ATTEMPTED_AT);
        entity.setLastSuccessAt(SUCCEEDED_AT);
        entity.setLastOutcome(outcome);
        return entity;
    }
}
