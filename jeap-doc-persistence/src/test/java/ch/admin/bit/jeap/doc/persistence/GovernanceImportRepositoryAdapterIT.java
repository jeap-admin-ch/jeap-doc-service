package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.governance.GovernanceImportOutcome;
import ch.admin.bit.jeap.doc.domain.governance.GovernanceImportState;
import ch.admin.bit.jeap.doc.domain.governance.GovernanceResourceKind;
import ch.admin.bit.jeap.doc.domain.port.GovernanceImportRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the governance imports have done, per kind, against a real PostgreSQL: every field survives the round
 * trip through the real columns. How the adapter reads rows is {@link GovernanceImportRepositoryAdapterTest}.
 */
class GovernanceImportRepositoryAdapterIT extends PostgresTestContainerBase {

    private static final Instant ATTEMPTED_AT = Instant.parse("2026-11-03T10:45:11Z");
    private static final Instant SUCCEEDED_AT = Instant.parse("2026-11-03T10:45:19Z");

    @Autowired
    private GovernanceImportRepository imports;

    @Test
    void save_thenEveryFieldComesBackUnchanged() {
        GovernanceImportState stored = new GovernanceImportState(GovernanceResourceKind.SYSTEM,
                "\"systems-index-1\"", true, 42, ATTEMPTED_AT, SUCCEEDED_AT, GovernanceImportOutcome.PARTIAL,
                "the upstream went away");

        imports.save(stored);

        assertThat(imports.state(GovernanceResourceKind.SYSTEM)).isEqualTo(stored);
    }
}
