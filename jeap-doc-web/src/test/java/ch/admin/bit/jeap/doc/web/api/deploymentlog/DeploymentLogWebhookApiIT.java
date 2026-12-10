package ch.admin.bit.jeap.doc.web.api.deploymentlog;

import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The Deployment Log Service's webhook call, and the import status.
 * <p>
 * No Deployment Log Service is configured for this context, so an accepted call's import finds the upstream
 * unconfigured and does nothing. These cases are about what the endpoints answer; what an import does is
 * {@code DeploymentLogImportTest}'s business.
 */
class DeploymentLogWebhookApiIT extends DocServiceIntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void notifyOfADeployment_withoutAToken_thenUnauthorized() throws Exception {
        mockMvc.perform(post(DeploymentLogApiPaths.WEBHOOK)
                        .contentType("application/json")
                        .content(body("event-unauthorized")))
                .andExpect(status().isUnauthorized());
    }

    /** The role is checked, not merely that a token is present. */
    @Test
    void notifyOfADeployment_whenTheCallerLacksTheRole_thenForbidden() throws Exception {
        mockMvc.perform(post(DeploymentLogApiPaths.WEBHOOK)
                        .with(authentication(tokenWithRoles(sitesRole("admin"))))
                        .contentType("application/json")
                        .content(body("event-forbidden")))
                .andExpect(status().isForbidden());
    }

    /** The governance webhook's role is a different resource and does not open this one. */
    @Test
    void notifyOfADeployment_withTheGovernanceRole_thenForbidden() throws Exception {
        mockMvc.perform(post(DeploymentLogApiPaths.WEBHOOK)
                        .with(authentication(tokenWithRoles(governanceNotificationsRole("write"))))
                        .contentType("application/json")
                        .content(body("event-governance")))
                .andExpect(status().isForbidden());
    }

    @Test
    void notifyOfADeployment_whenTheCallerMayOnlyRead_thenForbidden() throws Exception {
        mockMvc.perform(post(DeploymentLogApiPaths.WEBHOOK)
                        .with(authentication(tokenWithRoles(deploymentLogNotificationsRole("read"))))
                        .contentType("application/json")
                        .content(body("event-read-only")))
                .andExpect(status().isForbidden());
    }

    @Test
    void notifyOfADeployment_withTheRole_thenAccepted() throws Exception {
        mockMvc.perform(post(DeploymentLogApiPaths.WEBHOOK)
                        .with(webhookRole())
                        .contentType("application/json")
                        .content(body("event-accepted")))
                .andExpect(status().isAccepted());
    }

    /** A repeated event ID is answered as a new one is: the caller does not have to tell them apart. */
    @Test
    void notifyOfADeployment_whenTheEventIdIsRepeated_thenStillAccepted() throws Exception {
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post(DeploymentLogApiPaths.WEBHOOK).with(webhookRole())
                            .contentType("application/json")
                            .content(body("event-repeated")))
                    .andExpect(status().isAccepted());
        }
    }

    /** A call that names nothing readable is still accepted; it leads to a full import. */
    @Test
    void notifyOfADeployment_whenTheCallNamesNoDeployment_thenStillAccepted() throws Exception {
        mockMvc.perform(post(DeploymentLogApiPaths.WEBHOOK).with(webhookRole())
                        .contentType("application/json")
                        .content("{\"eventId\":\"event-unmappable\",\"type\":\"something-new\"}"))
                .andExpect(status().isAccepted());
    }

    @Test
    void notifyOfADeployment_withoutAnEventId_thenBadRequest() throws Exception {
        mockMvc.perform(post(DeploymentLogApiPaths.WEBHOOK).with(webhookRole())
                        .contentType("application/json")
                        .content("{\"type\":\"deployment-finished\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void imports_withTheSitesReadRole_thenEveryRunIsReported() throws Exception {
        mockMvc.perform(get(DeploymentLogApiPaths.IMPORTS)
                        .with(authentication(tokenWithRoles(sitesRole("read")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(false))
                .andExpect(jsonPath("$.imports[0].run").value("SCOPED"))
                .andExpect(jsonPath("$.imports[1].run").value("HOURLY"))
                .andExpect(jsonPath("$.imports[2].run").value("FULL"));
    }

    @Test
    void imports_withoutAToken_thenUnauthorized() throws Exception {
        mockMvc.perform(get(DeploymentLogApiPaths.IMPORTS)).andExpect(status().isUnauthorized());
    }

    @Test
    void requestAFullImport_whenTheCallerMayOnlyRead_thenForbidden() throws Exception {
        mockMvc.perform(post(DeploymentLogApiPaths.IMPORTS)
                        .with(authentication(tokenWithRoles(sitesRole("read")))))
                .andExpect(status().isForbidden());
    }

    @Test
    void requestAFullImport_whenNoDeploymentLogServiceIsConfigured_thenNotFound() throws Exception {
        mockMvc.perform(post(DeploymentLogApiPaths.IMPORTS)
                        .with(authentication(tokenWithRoles(sitesRole("admin")))))
                .andExpect(status().isNotFound());
    }

    private static RequestPostProcessor webhookRole() {
        return authentication(tokenWithRoles(deploymentLogNotificationsRole("write")));
    }

    private static String body(String eventId) {
        return """
                {"eventId":"%s","type":"deployment-finished","occurredAt":"2026-10-20T16:17:00+02:00",
                 "deployment":{"externalId":"orders-api-PROD-41","etag":"\\"sha256:9b1f\\"","day":"2026-10-20"},
                 "system":"orders","component":"orders-api","environment":"PROD","jiraIssueKeys":["SHOP-1"],
                 "currentStateChanged":true}""".formatted(eventId);
    }
}
