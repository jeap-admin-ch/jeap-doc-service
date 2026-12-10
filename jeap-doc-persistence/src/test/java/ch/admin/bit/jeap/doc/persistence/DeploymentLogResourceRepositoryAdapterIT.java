package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportOutcome;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportRun;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportState;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceRef;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The resources and the import state of the deployment-log import against a real PostgreSQL.
 */
class DeploymentLogResourceRepositoryAdapterIT extends PostgresTestContainerBase {

    private static final Instant IMPORTED_AT = Instant.parse("2026-12-10T08:00:00Z");

    @Autowired
    private DeploymentLogResourceRepository resources;

    @Autowired
    private DeploymentLogImportRepository imports;

    @Test
    void store_whenStoredAgainUnderAnotherCase_thenTheOneRowIsReplaced() {
        resources.store(List.of(resource(DeploymentLogResourceKind.CURRENT_STATE, "case-orders", "first")));

        resources.store(List.of(resource(DeploymentLogResourceKind.CURRENT_STATE, "CASE-ORDERS", "second")));

        assertThat(resources.findRefs(DeploymentLogResourceKind.CURRENT_STATE))
                .filteredOn(ref -> ref.key().equalsIgnoreCase("case-orders")).hasSize(1);
        assertThat(resources.find(DeploymentLogResourceKind.CURRENT_STATE, "case-orders")).get()
                .satisfies(stored -> assertThat(new String(stored.content(), StandardCharsets.UTF_8))
                        .isEqualTo("second"));
    }

    /** The environments and both indexes have a null key; each is one row of its kind. */
    @Test
    void store_whenUnkeyedKindsAreStored_thenEachKindKeepsOneRow() {
        resources.store(List.of(resource(DeploymentLogResourceKind.ENVIRONMENTS, null, "e1")));
        resources.store(List.of(resource(DeploymentLogResourceKind.ENVIRONMENTS, null, "e2"),
                resource(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, null, "j1")));

        assertThat(resources.findRefs(DeploymentLogResourceKind.ENVIRONMENTS)).hasSize(1);
        assertThat(resources.findRef(DeploymentLogResourceKind.ENVIRONMENTS, null)).get()
                .extracting(DeploymentLogResourceRef::etag).isEqualTo("\"e2\"");
        assertThat(resources.findRef(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, null)).get()
                .extracting(DeploymentLogResourceRef::etag).isEqualTo("\"j1\"");
    }

    @Test
    void replace_thenTheIndexIsStoredAndWhatItNoLongerListsGoes() {
        resources.store(List.of(resource(DeploymentLogResourceKind.VERSION_FLOWS, "replace-orders", "a"),
                resource(DeploymentLogResourceKind.VERSION_FLOWS, "replace-shipping", "a")));

        resources.replace(resource(DeploymentLogResourceKind.SYSTEMS_INDEX, null, "index"),
                List.of(new DeploymentLogResourceRef(DeploymentLogResourceKind.VERSION_FLOWS, "replace-shipping",
                        "\"a\"")));

        assertThat(resources.find(DeploymentLogResourceKind.VERSION_FLOWS, "replace-shipping")).isEmpty();
        assertThat(resources.findRef(DeploymentLogResourceKind.VERSION_FLOWS, "replace-orders")).get()
                .extracting(DeploymentLogResourceRef::etag).isEqualTo("\"a\"");
        assertThat(resources.findRef(DeploymentLogResourceKind.SYSTEMS_INDEX, null)).get()
                .extracting(DeploymentLogResourceRef::etag).isEqualTo("\"index\"");
    }

    @Test
    void replace_whenOneWriteFails_thenNothingOfItIsApplied() {
        resources.store(List.of(resource(DeploymentLogResourceKind.JIRA_ISSUES, "ROLLBACK", "kept")));
        DeploymentLogResource unwritable = new DeploymentLogResource(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, null,
                null, "x".getBytes(StandardCharsets.UTF_8), 1, IMPORTED_AT);

        assertThatThrownBy(() -> resources.replace(unwritable,
                List.of(new DeploymentLogResourceRef(DeploymentLogResourceKind.JIRA_ISSUES, "ROLLBACK", "\"kept\""))))
                .isInstanceOf(RuntimeException.class);

        assertThat(resources.find(DeploymentLogResourceKind.JIRA_ISSUES, "ROLLBACK")).isPresent();
    }

    @Test
    void importState_thenWhatWasSavedIsReadBackPerRun() {
        assertThat(imports.state(DeploymentLogImportRun.SCOPED).run()).isEqualTo(DeploymentLogImportRun.SCOPED);
        DeploymentLogImportState saved = new DeploymentLogImportState(DeploymentLogImportRun.FULL, 42, 37L, IMPORTED_AT,
                IMPORTED_AT, IMPORTED_AT, DeploymentLogImportOutcome.PARTIAL, "the day 2026-10-20: it was too large");

        imports.save(saved);

        assertThat(imports.state(DeploymentLogImportRun.FULL)).isEqualTo(saved);
    }

    private static DeploymentLogResource resource(DeploymentLogResourceKind kind, String key, String version) {
        byte[] content = version.getBytes(StandardCharsets.UTF_8);
        return new DeploymentLogResource(kind, key, "\"" + version + "\"", content, content.length, IMPORTED_AT);
    }
}
