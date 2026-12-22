package ch.admin.bit.jeap.doc.web.uiapi.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEntry;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinks;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogStages;
import ch.admin.bit.jeap.doc.web.uiapi.UiApiPaths;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * What a stage page reads. Which deployments a stage lists, and when anything is answered, is
 * {@code DeploymentLogStagesTest}'s business, and that it is open is {@code SecurityChainIT}'s.
 */
class DeploymentStageControllerTest {

    private static final DeploymentLogEntry DEPLOYED = new DeploymentLogEntry("orders-api-PROD-41", false, "SUCCESS",
            Instant.parse("2026-10-20T14:12:00Z"), Instant.parse("2026-10-20T14:15:05Z"), "pipeline", "orders",
            "orders-api", "PROD", List.of("CODE"), "2.4.0", List.of());
    private static final DeploymentLogEntry UNDEPLOYED = new DeploymentLogEntry("catalog-PROD-7", true, "STARTED",
            Instant.parse("2026-10-20T13:00:00Z"), null, null, "catalog", "catalog-web", "PROD", List.of(), null,
            List.of());

    private final DeploymentLogStages stages = mock(DeploymentLogStages.class);
    private MockMvcTester mvc;

    @BeforeEach
    void setUp() {
        when(stages.of(any())).thenReturn(Optional.empty());
        when(stages.of("PROD")).thenReturn(Optional.of(new DeploymentLogStages.Stage("PROD", 12, List.of(
                new DeploymentLogStages.Row(DEPLOYED, new DeploymentLogLinks("/systems/orders/",
                        "/systems/orders/components/orders-api/", Map.of())),
                new DeploymentLogStages.Row(UNDEPLOYED, DeploymentLogLinks.NONE)))));
        mvc = MockMvcTester.of(new DeploymentStageController(stages, JsonMapper.builder().build()));
    }

    /**
     * The fields the list shows, the deployments of the period it does not, and links relative to the site's root,
     * so the page resolves them against the site it is on.
     */
    @Test
    void get_thenTheDeploymentsOfTheStageAndThePagesTheyLinkTo() {
        MvcTestResult result = stage("PROD");

        assertThat(result).hasStatusOk().hasContentType(MediaType.APPLICATION_JSON)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
        assertThat(result.getResponse().getHeader(HttpHeaders.ETAG)).startsWith("W/\"sha256:");
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                {"environment":"PROD","total":12,"deployments":[
                  {"externalId":"orders-api-PROD-41","undeployment":false,"state":"SUCCESS",
                   "startedAt":"2026-10-20T14:12:00Z","endedAt":"2026-10-20T14:15:05Z","startedBy":"pipeline",
                   "system":"orders","component":"orders-api","deploymentTypes":["CODE"],"version":"2.4.0",
                   "links":{"system":"systems/orders/","component":"systems/orders/components/orders-api/"}},
                  {"externalId":"catalog-PROD-7","undeployment":true,"state":"STARTED",
                   "startedAt":"2026-10-20T13:00:00Z","endedAt":null,"startedBy":null,
                   "system":"catalog","component":"catalog-web","deploymentTypes":[],"version":null,
                   "links":{"system":null,"component":null}}]}
                """);
    }

    @Test
    void get_withTheTagOfTheLastAnswer_thenNotModified() {
        String etag = stage("PROD").getResponse().getHeader(HttpHeaders.ETAG);

        assertThat(mvc.get().uri(UiApiPaths.DEPLOYMENT_STAGE).queryParam("environment", "PROD")
                .header(HttpHeaders.IF_NONE_MATCH, etag))
                .hasStatus(304).body().isEmpty();
    }

    /** A deployment that joins the list changes the tag, so a page that asks again gets the new list. */
    @Test
    void get_whenTheListChanged_thenTheOldTagDoesNotMatch() {
        String etag = stage("PROD").getResponse().getHeader(HttpHeaders.ETAG);
        when(stages.of("PROD")).thenReturn(Optional.of(new DeploymentLogStages.Stage("PROD", 13, List.of(
                new DeploymentLogStages.Row(DEPLOYED, DeploymentLogLinks.NONE)))));

        MvcTestResult changed = mvc.get().uri(UiApiPaths.DEPLOYMENT_STAGE).queryParam("environment", "PROD")
                .header(HttpHeaders.IF_NONE_MATCH, etag).exchange();

        assertThat(changed).hasStatusOk().bodyJson().extractingPath("$.total").isEqualTo(13);
        assertThat(changed.getResponse().getHeader(HttpHeaders.ETAG)).isNotEqualTo(etag);
    }

    @Test
    void head_thenTheTagWithoutTheBody() {
        MvcTestResult result = mvc.head().uri(UiApiPaths.DEPLOYMENT_STAGE).queryParam("environment", "PROD")
                .exchange();

        assertThat(result).hasStatusOk();
        assertThat(result.getResponse().getHeader(HttpHeaders.ETAG)).startsWith("W/\"sha256:");
    }

    /** Every stage page asks, so nothing to show is no error a browser would report. */
    @Test
    void get_whenNothingIsShown_thenNoContent() {
        MvcTestResult result = stage("QA");

        assertThat(result).hasStatus(204).hasHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
        assertThat(result.getResponse().getContentLength()).isZero();
    }

    @Test
    void get_withoutAnEnvironment_thenAProblem() {
        MvcTestResult result = mvc.get().uri(UiApiPaths.DEPLOYMENT_STAGE).exchange();

        assertThat(result).hasStatus(400).hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Name the environment.");
    }

    private MvcTestResult stage(String environment) {
        return mvc.get().uri(UiApiPaths.DEPLOYMENT_STAGE).queryParam("environment", environment).exchange();
    }
}
