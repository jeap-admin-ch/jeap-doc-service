package ch.admin.bit.jeap.doc.web.api.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogNotification;
import ch.admin.bit.jeap.doc.web.WebSliceTestBase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * What the Deployment Log Service's webhook call is answered with, and what it is read as.
 * <p>
 * A slice, not a unit test: the binding of the body and the status codes only act on a request that goes
 * through Spring MVC. Who may call it is {@code ApiAuthorizationMatrixWebTest}'s. That a repeated event ID or a
 * call that names no deployment is still answered 202 follows from the controller answering 202 whatever the
 * webhook made of the call; what it makes of them is {@code DeploymentLogWebhookTest}'s. The contract with the
 * Deployment Log Service, with a real token, is jeap-doc-test's {@code WebhookContractsIT}.
 */
class DeploymentLogWebhookControllerWebTest extends WebSliceTestBase {

    @Test
    void notifyOfADeployment_thenAcceptedAndTheCallIsHandedOnAsItWasMade() {
        assertThat(mvc.perform(post(DeploymentLogApiPaths.WEBHOOK)
                .with(withRoles(role(null, "deployment-log-notifications", "write")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"eventId":"event-1","type":"deployment-finished","occurredAt":"2026-10-20T16:17:00+02:00",
                         "deployment":{"externalId":"orders-api-PROD-41","etag":"\\"sha256:9b1f\\"",
                                       "day":"2026-10-20"},
                         "system":"orders","component":"orders-api","environment":"PROD",
                         "jiraIssueKeys":["SHOP-1"],"currentStateChanged":true}"""))).hasStatus(202);

        verify(deploymentLogWebhook).notifyOf(new DeploymentLogNotification("event-1", "deployment-finished",
                "orders-api-PROD-41", "\"sha256:9b1f\"", "2026-10-20", "orders", "orders-api", "PROD",
                List.of("SHOP-1"), true));
    }

    /** The event ID is what a repeated delivery is recognized by, so a call without one cannot be taken. */
    @ParameterizedTest
    @ValueSource(strings = {"{\"type\":\"deployment-finished\"}", "{\"eventId\":\" \"}", "null"})
    void notifyOfADeployment_withoutAnEventId_thenBadRequest(String body) {
        assertThat(mvc.perform(post(DeploymentLogApiPaths.WEBHOOK)
                .with(withRoles(role(null, "deployment-log-notifications", "write")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))).hasStatus(400);

        verifyNoInteractions(deploymentLogWebhook);
    }
}
