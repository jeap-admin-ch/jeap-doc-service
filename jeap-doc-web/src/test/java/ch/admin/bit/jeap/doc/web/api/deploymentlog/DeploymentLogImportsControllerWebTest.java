package ch.admin.bit.jeap.doc.web.api.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportOutcome;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportRun;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportState;
import ch.admin.bit.jeap.doc.web.WebSliceTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * The state of the deployment-log imports, and asking for a full one.
 * <p>
 * A slice, not a unit test: the status codes and the JSON of the records only act on a request that goes
 * through Spring MVC. Who may call them is {@code ApiAuthorizationMatrixWebTest}'s; what the runs record is the
 * import tests'.
 */
class DeploymentLogImportsControllerWebTest extends WebSliceTestBase {

    @Test
    void imports_thenEveryRunWithWhatItLastDid() {
        when(deploymentLogImportStatus.isConfigured()).thenReturn(true);
        when(deploymentLogImportStatus.states()).thenReturn(List.of(
                new DeploymentLogImportState(DeploymentLogImportRun.SCOPED, 3, 3L, NOW.minusSeconds(60),
                        NOW.minusSeconds(60), NOW.minusSeconds(60), DeploymentLogImportOutcome.CHANGED, null),
                new DeploymentLogImportState(DeploymentLogImportRun.HOURLY, 0, null, NOW.minusSeconds(30),
                        null, null, DeploymentLogImportOutcome.FAILED, "503 from the Deployment Log Service"),
                DeploymentLogImportState.none(DeploymentLogImportRun.FULL)));

        MvcTestResult result = mvc.perform(get(DeploymentLogApiPaths.IMPORTS).with(withRoles(sitesRole("read"))));

        assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"configured":true,"imports":[
                  {"run":"SCOPED","deploymentCount":3,"lastAttemptAt":"2026-08-21T08:59:00Z",
                   "lastSuccessAt":"2026-08-21T08:59:00Z","lastOutcome":"CHANGED","failureReason":null},
                  {"run":"HOURLY","deploymentCount":0,"lastAttemptAt":"2026-08-21T08:59:30Z",
                   "lastSuccessAt":null,"lastOutcome":"FAILED","failureReason":"503 from the Deployment Log Service"},
                  {"run":"FULL","deploymentCount":0,"lastAttemptAt":null,"lastSuccessAt":null,"lastOutcome":null,
                   "failureReason":null}]}""");
    }

    @Test
    void requestAFullImport_thenAccepted() {
        when(deploymentLogImportStatus.isConfigured()).thenReturn(true);
        when(deploymentLogImportPickup.whenAskedForAFullImport()).thenReturn(true);

        assertThat(mvc.perform(post(DeploymentLogApiPaths.IMPORTS).with(withRoles(sitesRole("admin")))))
                .hasStatus(202);
    }

    /** Without a Deployment Log Service there is nothing to import, which is a 404 and not an import that fails. */
    @Test
    void requestAFullImport_whenNoDeploymentLogServiceIsConfigured_thenNotFoundAndNothingIsAskedFor() {
        assertThat(mvc.perform(post(DeploymentLogApiPaths.IMPORTS).with(withRoles(sitesRole("admin")))))
                .hasStatus(404);

        verify(deploymentLogImportPickup, never()).whenAskedForAFullImport();
    }

    /** An instance that is stopping takes no more work; another instance will, so asking again is what to do. */
    @Test
    void requestAFullImport_whenTheInstanceIsStopping_thenServiceUnavailable() {
        when(deploymentLogImportStatus.isConfigured()).thenReturn(true);
        when(deploymentLogImportPickup.whenAskedForAFullImport()).thenReturn(false);

        assertThat(mvc.perform(post(DeploymentLogApiPaths.IMPORTS).with(withRoles(sitesRole("admin")))))
                .hasStatus(503);
    }
}
