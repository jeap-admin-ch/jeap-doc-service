package ch.admin.bit.jeap.doc.web.uiapi.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDetails;
import ch.admin.bit.jeap.doc.web.uiapi.UiApiPaths;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What the details of a deployment answer where a site shows the deployment log. Which deployment is answered,
 * and when, is {@code DeploymentLogDetailsTest}'s business, and that it is open is {@code DeploymentDetailsIT}'s.
 */
class DeploymentDetailsControllerTest {

    private static final String EXTERNAL_ID = "orders-api-PROD-41";
    private static final String PAYLOAD = """
            {"externalId":"orders-api-PROD-41","etag":"sha256:9b1f","system":"orders","component":"orders-api",
             "environment":"PROD","startedAt":"2026-10-20T16:12:00+02:00","state":"SUCCESS",
             "addedLater":{"nested":[1,2]}}""";

    private final DeploymentLogDetails details = mock(DeploymentLogDetails.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        when(details.of(any())).thenReturn(Optional.empty());
        when(details.of(EXTERNAL_ID)).thenReturn(Optional.of(deployment(PAYLOAD)));
        mockMvc = MockMvcBuilders
                .standaloneSetup(new DeploymentDetailsController(details, JsonMapper.builder().build()))
                .build();
    }

    /** As the Deployment Log Service delivered it, a field this version does not know included. */
    @Test
    void get_thenTheDeploymentAsDeliveredAndNoLinksYet() throws Exception {
        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.deployment.externalId").value(EXTERNAL_ID))
                .andExpect(jsonPath("$.deployment.startedAt").value("2026-10-20T16:12:00+02:00"))
                .andExpect(jsonPath("$.deployment.addedLater.nested[1]").value(2))
                .andExpect(jsonPath("$.links").isMap())
                .andExpect(jsonPath("$.links").isEmpty())
                .andExpect(header().string(HttpHeaders.ETAG, startsWith("W/\"sha256:")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"));
    }

    @Test
    void get_withTheTagOfTheLastAnswer_thenNotModified() throws Exception {
        String etag = mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID)
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified())
                .andExpect(content().bytes(new byte[0]));
    }

    /** A deployment imported again with another payload is another answer, and the old tag does not match it. */
    @Test
    void get_whenTheDeploymentChanged_thenTheOldTagDoesNotMatch() throws Exception {
        String etag = mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        when(details.of(EXTERNAL_ID)).thenReturn(Optional.of(deployment(PAYLOAD.replace("SUCCESS", "FAILURE"))));

        String changed = mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID)
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deployment.state").value("FAILURE"))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(changed).isNotEqualTo(etag);
    }

    @Test
    void head_thenTheTagWithoutTheBody() throws Exception {
        mockMvc.perform(head(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, startsWith("W/\"sha256:")));
    }

    @Test
    void get_whenNothingIsAnswered_thenAProblemDocument() throws Exception {
        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", "orders-api-PROD-42"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().doesNotExist(HttpHeaders.ETAG))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Not Found"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.instance").value(UiApiPaths.DEPLOYMENT_DETAILS));
    }

    private static DeploymentLogDeployment deployment(String payload) {
        return new DeploymentLogDeployment(EXTERNAL_ID, LocalDate.of(2026, 10, 20), "sha256:9b1f", "orders",
                "orders-api", "PROD", Instant.parse("2026-10-20T14:12:00Z"),
                payload.getBytes(StandardCharsets.UTF_8));
    }
}
