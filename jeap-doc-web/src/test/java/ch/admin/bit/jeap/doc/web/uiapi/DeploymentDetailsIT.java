package ch.admin.bit.jeap.doc.web.uiapi;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The details of a deployment a page reads: open and read-only, and silent while no site shows the deployment
 * log - which no site of this context does. What the answer looks like where one does is
 * {@code DeploymentDetailsControllerTest}'s business, and what the reader sees of it
 * {@code DeploymentDetailsBrowserIT}'s.
 * <p>
 * What the class stores it removes again, since every class of this module shares the database.
 */
class DeploymentDetailsIT extends DocServiceIntegrationTestBase {

    /** A day no other class stores deployments on. */
    private static final LocalDate DAY = LocalDate.of(2001, 2, 3);
    private static final String EXTERNAL_ID = "details-it-orders-api-PROD-1";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DeploymentLogDeploymentRepository deployments;

    @BeforeEach
    void storeADeployment() {
        deployments.store(new DeploymentLogDeployment(EXTERNAL_ID, DAY, "sha256:1", "orders", "orders-api", "PROD",
                Instant.parse("2001-02-03T10:00:00Z"),
                ("{\"externalId\":\"" + EXTERNAL_ID + "\"}").getBytes(StandardCharsets.UTF_8)), Instant.now());
    }

    @AfterEach
    void removeIt() {
        deployments.removeDays(List.of(DAY));
    }

    /** It is stored, but no open site shows it - so this does not either. */
    @Test
    void get_whenNoSiteShowsTheDeploymentLog_thenAStoredDeploymentIsNotFoundWithoutAToken() throws Exception {
        assertThat(deployments.find(EXTERNAL_ID)).isPresent();

        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.instance").value(UiApiPaths.DEPLOYMENT_DETAILS));
    }

    @Test
    void get_whenNoIdentifierIsNamed_thenNotFound() throws Exception {
        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS))
                .andExpect(status().isNotFound());
    }

    @Test
    void writing_thenRefused() throws Exception {
        int post = mockMvc.perform(post(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID))
                .andReturn().getResponse().getStatus();
        int put = mockMvc.perform(put(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID))
                .andReturn().getResponse().getStatus();

        assertThat(List.of(post, put)).allSatisfy(status -> assertThat(status).isIn(401, 403));
    }
}
