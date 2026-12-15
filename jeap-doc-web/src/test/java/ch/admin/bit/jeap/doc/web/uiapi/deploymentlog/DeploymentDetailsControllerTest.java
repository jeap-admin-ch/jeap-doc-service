package ch.admin.bit.jeap.doc.web.uiapi.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDetails;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssueLink;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinks;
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
 * What the details of a deployment answer where a site shows the deployment log. Which deployment is answered,
 * and when, is {@code DeploymentLogDetailsTest}'s business, and that it is open is {@code SecurityChainIT}'s.
 */
class DeploymentDetailsControllerTest {

    private static final String EXTERNAL_ID = "orders-api-PROD-41";
    private static final DeploymentLogLinks NO_LINKS = new DeploymentLogLinks(null, null, Map.of());

    private final DeploymentLogDetails details = mock(DeploymentLogDetails.class);
    private MockMvcTester mvc;

    @BeforeEach
    void setUp() {
        when(details.shown(any())).thenReturn(Optional.empty());
        when(details.shown(EXTERNAL_ID)).thenReturn(Optional.of(shown("2026-10-20T14:12:00Z", NO_LINKS)));
        mvc = MockMvcTester.of(new DeploymentDetailsController(details, JsonMapper.builder().build()));
    }

    @Test
    void get_thenThePublishedDeploymentFieldsAndItsLinks() {
        MvcTestResult result = details(EXTERNAL_ID);

        assertThat(result).hasStatusOk().hasContentType(MediaType.APPLICATION_JSON)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
        assertThat(result.getResponse().getHeader(HttpHeaders.ETAG)).startsWith("W/\"sha256:");
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                {"deployment":{"externalId":"orders-api-PROD-41","kind":"DEPLOYMENT","state":"SUCCESS",
                               "message":null,"startedAt":"2026-10-20T14:12:00Z",
                               "endedAt":"2026-10-20T14:15:00Z","startedBy":"deploy-bot",
                               "system":"orders","component":"orders-api","environment":"PROD",
                               "sequence":"NEW","deploymentTypes":["CODE"],
                               "version":{"name":"1.2.0","versionControlUrl":"https://git.example/c/1",
                                          "deploymentUnit":{"type":"DOCKER_IMAGE",
                                                            "coordinates":"orders-api:1.2.0",
                                                            "artifactRepositoryUrl":null}},
                               "target":{"type":"AWS","url":null,"details":"cluster: orders"},
                               "remedyChange":{"id":"CHG-1","url":null},
                               "links":[{"label":"Pipeline run","url":"https://ci.example/run/1"}],
                               "buildJobLinks":[],
                               "properties":{"region":"north"},
                               "changelog":{"comment":null,"comparedToVersion":"1.1.0",
                                            "jiraIssues":[{"key":"ORD-9",
                                                           "url":"https://jira.example/browse/ORD-9"}]}},
                 "links":{"jiraIssuePages":{}}}
                """);
    }

    /**
     * Relative to the site's root, so the details page resolves them against the site it is on and the answer
     * names no site.
     */
    @Test
    void get_thenThePagesOfTheDeploymentSiteItLinksToRelativeToTheSiteRoot() {
        when(details.shown(EXTERNAL_ID)).thenReturn(Optional.of(shown("2026-10-20T14:12:00Z",
                new DeploymentLogLinks("/systems/orders/", "/systems/orders/components/orders-api/",
                        Map.of("ORD-9", "/changes/ord/ord-9/", "ORD-10", "/changes/ord/ord-10/")))));

        assertThat(details(EXTERNAL_ID)).hasStatusOk().bodyJson().extractingPath("$.links").isEqualTo(Map.of(
                "system", "systems/orders/",
                "component", "systems/orders/components/orders-api/",
                "jiraIssuePages", Map.of("ORD-9", "changes/ord/ord-9/", "ORD-10", "changes/ord/ord-10/")));
    }

    /** A page that appears changes the answer, so a reader holding the old tag gets the new links. */
    @Test
    void get_whenTheLinksChanged_thenTheOldTagDoesNotMatch() {
        String etag = details(EXTERNAL_ID).getResponse().getHeader(HttpHeaders.ETAG);
        when(details.shown(EXTERNAL_ID)).thenReturn(Optional.of(shown("2026-10-20T14:12:00Z",
                new DeploymentLogLinks("/systems/orders/", null, Map.of()))));

        assertThat(mvc.get().uri(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID)
                .header(HttpHeaders.IF_NONE_MATCH, etag))
                .hasStatusOk().bodyJson().extractingPath("$.links.system").isEqualTo("systems/orders/");
    }

    @Test
    void get_withTheTagOfTheLastAnswer_thenNotModified() {
        String etag = details(EXTERNAL_ID).getResponse().getHeader(HttpHeaders.ETAG);

        assertThat(mvc.get().uri(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID)
                .header(HttpHeaders.IF_NONE_MATCH, etag))
                .hasStatus(304).body().isEmpty();
    }

    @Test
    void get_whenPublishedDetailsChanged_thenTheOldTagDoesNotMatch() {
        String etag = details(EXTERNAL_ID).getResponse().getHeader(HttpHeaders.ETAG);
        when(details.shown(EXTERNAL_ID)).thenReturn(Optional.of(shown("2026-10-20T14:13:00Z", NO_LINKS)));

        MvcTestResult changed = mvc.get().uri(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID)
                .header(HttpHeaders.IF_NONE_MATCH, etag).exchange();

        assertThat(changed).hasStatusOk().bodyJson().extractingPath("$.deployment.startedAt")
                .isEqualTo("2026-10-20T14:13:00Z");
        assertThat(changed.getResponse().getHeader(HttpHeaders.ETAG)).isNotEqualTo(etag);
    }

    @Test
    void head_thenTheTagWithoutTheBody() {
        MvcTestResult result = mvc.head().uri(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID)
                .exchange();

        assertThat(result).hasStatusOk();
        assertThat(result.getResponse().getHeader(HttpHeaders.ETAG)).startsWith("W/\"sha256:");
    }

    @Test
    void get_whenNothingIsAnswered_thenAProblemDocument() {
        MvcTestResult result = details("orders-api-PROD-42");

        assertThat(result).hasStatus(404).hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-store")
                .doesNotContainHeader(HttpHeaders.ETAG);
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                {"type":"about:blank","title":"Not Found","status":404,"instance":"%s"}"""
                .formatted(UiApiPaths.DEPLOYMENT_DETAILS));
    }

    /** The identifier is optional, so a request without one is answered like an unknown one rather than a 400. */
    @Test
    void get_withoutAnIdentifier_thenNotFound() {
        assertThat(mvc.get().uri(UiApiPaths.DEPLOYMENT_DETAILS))
                .hasStatus(404).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    private MvcTestResult details(String externalId) {
        return mvc.get().uri(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", externalId).exchange();
    }

    private static DeploymentLogDetails.Shown shown(String startedAt, DeploymentLogLinks links) {
        return new DeploymentLogDetails.Shown(new DeploymentLogDetails.Deployment(EXTERNAL_ID, "DEPLOYMENT",
                "SUCCESS", null, Instant.parse(startedAt), Instant.parse("2026-10-20T14:15:00Z"), "deploy-bot",
                "orders", "orders-api", "PROD", "NEW", List.of("CODE"),
                new DeploymentLogDetails.Version("1.2.0", "https://git.example/c/1",
                        new DeploymentLogDetails.DeploymentUnit("DOCKER_IMAGE", "orders-api:1.2.0", null)),
                new DeploymentLogDetails.Target("AWS", null, "cluster: orders"),
                new DeploymentLogDetails.RemedyChange("CHG-1", null),
                List.of(new DeploymentLogDetails.Link("Pipeline run", "https://ci.example/run/1")), List.of(),
                Map.of("region", "north"), new DeploymentLogDetails.Changelog(null, "1.1.0",
                        List.of(new DeploymentLogJiraIssueLink("ORD-9", "https://jira.example/browse/ORD-9")))),
                links);
    }
}
