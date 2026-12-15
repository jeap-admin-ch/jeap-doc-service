package ch.admin.bit.jeap.doc.web.uiapi.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDetails;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssueLink;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinks;
import ch.admin.bit.jeap.doc.web.uiapi.UiApiPaths;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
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
 * and when, is {@code DeploymentLogDetailsTest}'s business, and that it is open is {@code SecurityChainIT}'s.
 */
class DeploymentDetailsControllerTest {

    private static final String EXTERNAL_ID = "orders-api-PROD-41";
    private static final DeploymentLogLinks NO_LINKS = new DeploymentLogLinks(null, null, Map.of());

    private final DeploymentLogDetails details = mock(DeploymentLogDetails.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        when(details.shown(any())).thenReturn(Optional.empty());
        when(details.shown(EXTERNAL_ID)).thenReturn(Optional.of(shown("2026-10-20T14:12:00Z", NO_LINKS)));
        mockMvc = MockMvcBuilders
                .standaloneSetup(new DeploymentDetailsController(details, JsonMapper.builder().build()))
                .build();
    }

    @Test
    void get_thenThePublishedDeploymentFieldsAndItsLinks() throws Exception {
        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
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
                        """, JsonCompareMode.STRICT))
                .andExpect(header().string(HttpHeaders.ETAG, startsWith("W/\"sha256:")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"));
    }

    /**
     * Relative to the site's root, so the details page resolves them against the site it is on and the answer
     * names no site.
     */
    @Test
    void get_thenThePagesOfTheDeploymentSiteItLinksToRelativeToTheSiteRoot() throws Exception {
        when(details.shown(EXTERNAL_ID)).thenReturn(Optional.of(shown("2026-10-20T14:12:00Z",
                new DeploymentLogLinks("/systems/orders/", "/systems/orders/components/orders-api/",
                        Map.of("ORD-9", "/changes/ord/ord-9/", "ORD-10", "/changes/ord/ord-10/")))));

        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.links.system").value("systems/orders/"))
                .andExpect(jsonPath("$.links.component").value("systems/orders/components/orders-api/"))
                .andExpect(jsonPath("$.links.jiraIssuePages.ORD-9").value("changes/ord/ord-9/"))
                .andExpect(jsonPath("$.links.jiraIssuePages.ORD-10").value("changes/ord/ord-10/"));
    }

    /** A page that appears changes the answer, so a reader holding the old tag gets the new links. */
    @Test
    void get_whenTheLinksChanged_thenTheOldTagDoesNotMatch() throws Exception {
        String etag = mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        when(details.shown(EXTERNAL_ID)).thenReturn(Optional.of(shown("2026-10-20T14:12:00Z",
                new DeploymentLogLinks("/systems/orders/", null, Map.of()))));

        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID)
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.links.system").value("systems/orders/"));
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

    @Test
    void get_whenPublishedDetailsChanged_thenTheOldTagDoesNotMatch() throws Exception {
        String etag = mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        when(details.shown(EXTERNAL_ID)).thenReturn(Optional.of(shown("2026-10-20T14:13:00Z", NO_LINKS)));

        String changed = mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS).queryParam("externalId", EXTERNAL_ID)
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deployment.startedAt").value("2026-10-20T14:13:00Z"))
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

    /** The identifier is optional, so a request without one is answered like an unknown one rather than a 400. */
    @Test
    void get_withoutAnIdentifier_thenNotFound() throws Exception {
        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_DETAILS))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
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
