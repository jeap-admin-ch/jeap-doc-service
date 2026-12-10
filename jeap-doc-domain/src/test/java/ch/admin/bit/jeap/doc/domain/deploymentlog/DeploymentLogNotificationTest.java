package ch.admin.bit.jeap.doc.domain.deploymentlog;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a webhook call asks to be read - the table of fields in the design of the import.
 */
class DeploymentLogNotificationTest {

    @Test
    void scope_ofAFinishedDeployment_thenTheDeploymentTheFlowsTheCurrentStateAndTheIssuesAreRead() {
        DeploymentLogImportScope scope = finished(true, List.of("ORD-12", "ship-3")).scope().orElseThrow();

        assertThat(scope.deployments()).containsExactly(new DeploymentLogImportScope.DeploymentNotice(
                "orders-prod-1", "\"sha256:1\"", LocalDate.of(2026, 12, 10)));
        assertThat(scope.versionFlowSystems()).containsExactly("orders");
        assertThat(scope.currentStateSystems()).containsExactly("orders");
        assertThat(scope.jiraProjects()).containsExactly("ORD", "SHIP");
    }

    @Test
    void scope_whenTheCurrentStateDidNotChange_thenItIsNotRead() {
        assertThat(finished(false, List.of()).scope().orElseThrow().currentStateSystems()).isEmpty();
    }

    /** The issues report how far a deployment got, which a start has not changed yet. */
    @Test
    void scope_ofAStartedDeployment_thenNoIssuesAreRead() {
        DeploymentLogNotification started = new DeploymentLogNotification("e", "deployment-started",
                "orders-prod-1", null, "2026-12-10", "orders", "orders-service", "PROD", List.of("ORD-12"), false);

        assertThat(started.scope().orElseThrow().jiraProjects()).isEmpty();
    }

    @Test
    void scope_whenAKeyIsNoIssueKey_thenItIsLeftOut() {
        assertThat(finished(false, List.of("not a key", "ORD-1")).scope().orElseThrow().jiraProjects())
                .containsExactly("ORD");
    }

    @Test
    void scope_whenTheTypeIsUnknown_thenTheCallCannotBeMapped() {
        assertThat(withType("deployment-exploded").scope()).isEmpty();
    }

    @Test
    void scope_whenTheDayIsNoDate_thenTheCallCannotBeMapped() {
        DeploymentLogNotification noDate = new DeploymentLogNotification("e", "deployment-finished",
                "orders-prod-1", null, "yesterday", "orders", null, null, null, true);

        assertThat(noDate.scope()).isEmpty();
    }

    @Test
    void scope_whenNoSystemIsNamed_thenTheCallCannotBeMapped() {
        DeploymentLogNotification noSystem = new DeploymentLogNotification("e", "deployment-finished",
                "orders-prod-1", null, "2026-12-10", " ", null, null, null, true);

        assertThat(noSystem.scope()).isEmpty();
    }

    @Test
    void scope_whenAResourceNameContainsControls_thenItCannotAddressAScopedImport() {
        var badSystem = new DeploymentLogNotification("e", "deployment-finished", "orders-1", null,
                "2026-12-10", "orders\r\nshipping", null, null, null, false);
        var badId = new DeploymentLogNotification("e", "deployment-finished", "orders\u001b-1", null,
                "2026-12-10", "orders", null, null, null, false);

        assertThat(badSystem.scope()).isEmpty();
        assertThat(badId.scope()).isEmpty();
    }

    private static DeploymentLogNotification finished(boolean currentStateChanged, List<String> issues) {
        return new DeploymentLogNotification("e", "deployment-finished", "orders-prod-1", "\"sha256:1\"",
                "2026-12-10", "orders", "orders-service", "PROD", issues, currentStateChanged);
    }

    private static DeploymentLogNotification withType(String type) {
        return new DeploymentLogNotification("e", type, "orders-prod-1", null, "2026-12-10", "orders", null, null,
                null, true);
    }

}
