package ch.admin.bit.jeap.doc.domain.deploymentlog;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DeploymentLogImportScopeTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

    @Test
    void merge_thenTheUnionIsRead() {
        DeploymentLogImportScope merged = scope("a", "\"1\"", "orders", true, "ORD")
                .merge(scope("b", "\"1\"", "shipping", false, "SHIP"));

        assertThat(merged.deployments()).extracting(DeploymentLogImportScope.DeploymentNotice::externalId)
                .containsExactly("a", "b");
        assertThat(merged.versionFlowSystems()).containsExactly("orders", "shipping");
        assertThat(merged.currentStateSystems()).containsExactly("orders");
        assertThat(merged.jiraProjects()).containsExactly("ORD", "SHIP");
    }

    /** Calls are merged in the order they arrive, so the later call's tag is the one to wait for. */
    @Test
    void merge_whenBothNameADeployment_thenTheLaterTagWins() {
        DeploymentLogImportScope merged = scope("a", "\"1\"", "orders", false, null)
                .merge(scope("a", "\"2\"", "orders", false, null));

        assertThat(merged.deployments()).extracting(DeploymentLogImportScope.DeploymentNotice::etag)
                .containsExactly("\"2\"");
    }

    @Test
    void merge_thenSystemsAreComparedIgnoringCase() {
        DeploymentLogImportScope merged = scope("a", null, "Orders", false, null)
                .merge(scope("b", null, "orders", false, null));

        assertThat(merged.versionFlowSystems()).hasSize(1);
    }

    @Test
    void empty_thenItIsEmptyAndMergesToTheOther() {
        DeploymentLogImportScope other = scope("a", null, "orders", false, null);

        assertThat(DeploymentLogImportScope.empty().isEmpty()).isTrue();
        assertThat(DeploymentLogImportScope.empty().merge(other)).isSameAs(other);
        assertThat(other.merge(DeploymentLogImportScope.empty())).isSameAs(other);
    }

    /** The webhook-to-publication metric starts at the first call a merged scope serves, whatever the order. */
    @Test
    void merge_thenTheEarlierNotificationIsKept() {
        Instant first = Instant.parse("2026-12-10T10:00:00Z");
        DeploymentLogImportScope earlier = scope("a", null, "orders", false, null).notifiedAt(first);
        DeploymentLogImportScope later = scope("b", null, "orders", false, null).notifiedAt(first.plusSeconds(9));
        DeploymentLogImportScope unknown = scope("c", null, "orders", false, null);

        assertThat(earlier.merge(later).notifiedAt()).isEqualTo(first);
        assertThat(later.merge(earlier).notifiedAt()).isEqualTo(first);
        assertThat(unknown.merge(later).notifiedAt()).isEqualTo(first.plusSeconds(9));
        assertThat(later.merge(unknown).notifiedAt()).isEqualTo(first.plusSeconds(9));
    }

    /** When the calls arrived is not part of what a scope names. */
    @Test
    void equals_ignoresWhenTheCallsArrived() {
        DeploymentLogImportScope named = scope("a", null, "orders", false, null);

        assertThat(named.notifiedAt(Instant.EPOCH)).isEqualTo(named);
    }

    private static DeploymentLogImportScope scope(String externalId, String etag, String system,
                                                  boolean currentStateChanged, String project) {
        return DeploymentLogImportScope.of(new DeploymentLogImportScope.DeploymentNotice(externalId, etag, DAY),
                system, currentStateChanged, project == null ? Set.of() : Set.of(project));
    }
}
