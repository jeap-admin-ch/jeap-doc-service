package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportKind;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportState;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ImportOutcome;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureImportRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the imports of one environment and kind have done, against a real PostgreSQL.
 * <p>
 * The row is the evidence an operator reads and the memory a run uses to skip work the one before it already
 * did, so what matters here is that every field of it survives the round trip through the real columns. How
 * the adapter reads rows a newer version wrote is {@link ArchitectureImportRepositoryAdapterTest}.
 */
class ArchitectureImportRepositoryAdapterIT extends PostgresTestContainerBase {

    private static final Instant ATTEMPTED_AT = Instant.parse("2026-08-28T08:00:11Z");
    private static final Instant SUCCEEDED_AT = Instant.parse("2026-08-28T08:00:19Z");

    @Autowired
    private ArchitectureImportRepository imports;

    @Test
    void save_thenEveryFieldComesBackUnchanged() {
        ArchitectureImportState stored = new ArchitectureImportState("round-trip",
                ArchitectureImportKind.OPENAPI_SPEC, "a-content-hash", "an-etag", true, 42, ATTEMPTED_AT,
                SUCCEEDED_AT, ImportOutcome.PARTIAL, "the upstream went away");

        imports.save(stored);

        assertThat(imports.state("round-trip", ArchitectureImportKind.OPENAPI_SPEC)).isEqualTo(stored);
    }
}
