package ch.admin.bit.jeap.doc.web.uiapi;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The deployment excerpt on an instance where no site shows the deployment log - which no site of this context
 * does: whatever is stored, nothing is answered, since no open site would show it.
 */
class DeploymentExcerptWithoutSiteIT extends DocServiceIntegrationTestBase {

    /** A day no other class stores deployments on. */
    private static final LocalDate DAY = LocalDate.of(2001, 3, 5);
    private static final String EXTERNAL_ID = "excerpt-nosite-orders-api-PROD-1";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DeploymentLogDeploymentRepository deployments;

    @BeforeEach
    void storeADeployment() {
        deployments.store(new DeploymentLogDeployment(EXTERNAL_ID, DAY, "sha256:1", "orders", "orders-api", "PROD",
                Instant.parse("2001-03-05T10:00:00Z"),
                ("{\"externalId\":\"" + EXTERNAL_ID + "\"}").getBytes(StandardCharsets.UTF_8)), Instant.now());
    }

    @AfterEach
    void removeIt() {
        deployments.removeDays(List.of(DAY));
    }

    @Test
    void get_whenNoSiteShowsTheDeploymentLog_thenNoContentWithoutAToken() throws Exception {
        assertThat(deployments.find(EXTERNAL_ID)).isPresent();

        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_EXCERPT).queryParam("component", "orders-api"))
                .andExpect(status().isNoContent());
    }
}
