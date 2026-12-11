package ch.admin.bit.jeap.doc.web.uiapi;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinkLookup;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogLinkLookupRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The deployment excerpt a page reads: open, answered from what the import stored as it stored it, revalidated by
 * a weak entity tag.
 * <p>
 * The Deployment Log Service this context is configured with is a port nothing listens on: an answer at all says
 * it was not asked. What the class stores it removes again, since every class of this module shares the database.
 */
class DeploymentExcerptIT extends DocServiceIntegrationTestBase {

    private static final String SITE = "excerptdeploy";
    private static final String ROOT = "/site/" + SITE;

    /** A day no other class stores deployments on. */
    private static final LocalDate DAY = LocalDate.of(2001, 3, 4);
    private static final Instant STARTED = Instant.parse("2001-03-04T10:00:00Z");
    private static final Instant FAILED = Instant.parse("2001-03-04T11:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DeploymentLogResourceRepository resources;

    @Autowired
    private DeploymentLogDeploymentRepository deployments;

    @Autowired
    private DeploymentLogLinkLookupRepository lookups;

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void siteProperties(DynamicPropertyRegistry registry) {
        registry.add("jeap.doc.sites." + SITE + ".title", () -> "Deployments");
        registry.add("jeap.doc.sites." + SITE + ".per-environment", () -> "false");
        registry.add("jeap.doc.sites." + SITE + ".content", () -> "deployment-log");
        registry.add("jeap.doc.sites." + SITE + ".publish-on-upload", () -> "false");
        registry.add("jeap.doc.deploymentlog.url", () -> "http://localhost:1/deploymentlog");
        registry.add("jeap.doc.deploymentlog.client-registration", () -> "deploymentlog");
        registry.add("jeap.doc.deploymentlog.import.cron", () -> "-");
        registry.add("jeap.doc.deploymentlog.import.full-cron", () -> "-");
        registry.add("spring.security.oauth2.client.registration.deploymentlog.client-id", () -> "doc-service");
        registry.add("spring.security.oauth2.client.registration.deploymentlog.client-secret", () -> "secret");
        registry.add("spring.security.oauth2.client.registration.deploymentlog.authorization-grant-type",
                () -> "client_credentials");
        registry.add("spring.security.oauth2.client.registration.deploymentlog.provider", () -> "deploymentlog");
        registry.add("spring.security.oauth2.client.provider.deploymentlog.token-uri",
                () -> "http://localhost:1/auth/realms/test/protocol/openid-connect/token");
    }

    @BeforeEach
    void storeTheDeploymentLog() {
        store(DeploymentLogResourceKind.SYSTEMS_INDEX, null, """
                {"systems": [{"name": "orders", "components": [{"name": "orders-api", "active": true}]}]}
                """);
        store(DeploymentLogResourceKind.CURRENT_STATE, "orders", """
                {"system": "orders", "components": [{"name": "orders-api", "active": true, "environments": [
                   {"environment": "PROD", "version": "2.4.0-20010303120000", "deployedAt": "%s",
                    "externalId": "excerpt-orders-api-PROD-1", "drift": "CONSISTENT"}]}]}
                """.formatted(STARTED));
        deployment("excerpt-orders-api-PROD-1", "SUCCESS", STARTED, "PROD", "2.4.0-20010303120000");
        deployment("excerpt-orders-api-PROD-2", "FAILURE", FAILED, "PROD", "2.5.0");
        lookups.store(SITE, new DeploymentLogLinkLookup(Instant.parse("2001-03-04T12:00:00Z"),
                Map.of("orders", "/systems/orders/"),
                Map.of("orders", Map.of("orders-api", "/systems/orders/components/orders-api/")), Map.of()));
    }

    @AfterEach
    void forgetIt() {
        deployments.removeDays(List.of(DAY));
        jdbc.update("delete from deploymentlog_link_lookup where site_id = ?", SITE);
        jdbc.update("delete from deploymentlog_resource where kind in (?, ?)",
                DeploymentLogResourceKind.SYSTEMS_INDEX.name(), DeploymentLogResourceKind.CURRENT_STATE.name());
    }

    @Test
    void get_withoutAToken_thenTheExcerptAsStored() throws Exception {
        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_EXCERPT).queryParam("component", "orders-api", "shipping-api"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(header().string(HttpHeaders.ETAG, startsWith("W/\"sha256:")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"))
                .andExpect(jsonPath("$.components.length()").value(1))
                .andExpect(jsonPath("$.components[0].name").value("orders-api"))
                .andExpect(jsonPath("$.components[0].system.name").value("orders"))
                .andExpect(jsonPath("$.components[0].system.link").value(ROOT + "/systems/orders/"))
                .andExpect(jsonPath("$.components[0].link").value(ROOT + "/systems/orders/components/orders-api/"))
                .andExpect(jsonPath("$.components[0].current[0].environment").value("PROD"))
                .andExpect(jsonPath("$.components[0].current[0].version").value("2.4.0-20010303120000"))
                .andExpect(jsonPath("$.components[0].current[0].deployedAt").value(inOwnZone(STARTED)))
                .andExpect(jsonPath("$.components[0].current[0].state").value("SUCCESS"))
                .andExpect(jsonPath("$.components[0].current[0].details")
                        .value(ROOT + "/deployment/?id=excerpt-orders-api-PROD-1"))
                .andExpect(jsonPath("$.components[0].lastDeployments.length()").value(2))
                .andExpect(jsonPath("$.components[0].lastDeployments[0].state").value("FAILURE"))
                .andExpect(jsonPath("$.components[0].lastDeployments[0].startedAt").value(inOwnZone(FAILED)))
                .andExpect(jsonPath("$.components[0].lastDeployments[0].undeployment").value(false))
                .andExpect(jsonPath("$.components[0].lastDeployments[1].version").value("2.4.0-20010303120000"));
    }

    @Test
    void get_withTheTagOfTheLastAnswer_thenNotModified() throws Exception {
        MvcResult first = mockMvc.perform(get(UiApiPaths.DEPLOYMENT_EXCERPT).queryParam("component", "orders-api"))
                .andExpect(status().isOk()).andReturn();
        String tag = first.getResponse().getHeader(HttpHeaders.ETAG);

        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_EXCERPT).queryParam("component", "orders-api")
                        .header(HttpHeaders.IF_NONE_MATCH, tag))
                .andExpect(status().isNotModified());
    }

    /** A deployment the import stores later changes the answer, and with it the tag. */
    @Test
    void get_afterANewDeployment_thenAnotherTag() throws Exception {
        String before = mockMvc.perform(get(UiApiPaths.DEPLOYMENT_EXCERPT).queryParam("component", "orders-api"))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        deployment("excerpt-orders-api-PROD-3", "STARTED", Instant.parse("2001-03-04T13:00:00Z"), "PROD", "2.5.1");

        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_EXCERPT).queryParam("component", "orders-api")
                        .header(HttpHeaders.IF_NONE_MATCH, before))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components[0].lastDeployments[0].state").value("STARTED"));
    }

    @Test
    void get_whenNoneOfTheComponentsIsKnown_thenNoContent() throws Exception {
        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_EXCERPT).queryParam("component", "shipping-api"))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"))
                .andExpect(content().bytes(new byte[0]));
    }

    @Test
    void get_withoutAComponent_thenABadRequestAsAProblemDocument() throws Exception {
        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_EXCERPT))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.instance").value(UiApiPaths.DEPLOYMENT_EXCERPT));
    }

    @Test
    void get_withTooManyComponents_thenABadRequest() throws Exception {
        String[] names = IntStream.rangeClosed(0, 100).mapToObj(index -> "component-" + index)
                .toArray(String[]::new);

        mockMvc.perform(get(UiApiPaths.DEPLOYMENT_EXCERPT).queryParam("component", names))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Name at most 100 components."));
    }

    @Test
    void writing_thenRefused() throws Exception {
        int post = mockMvc.perform(post(UiApiPaths.DEPLOYMENT_EXCERPT).queryParam("component", "orders-api"))
                .andReturn().getResponse().getStatus();
        int put = mockMvc.perform(put(UiApiPaths.DEPLOYMENT_EXCERPT).queryParam("component", "orders-api"))
                .andReturn().getResponse().getStatus();

        assertThat(List.of(post, put)).allSatisfy(status -> assertThat(status).isIn(401, 403));
    }

    private void store(DeploymentLogResourceKind kind, String key, String json) {
        byte[] content = json.getBytes(StandardCharsets.UTF_8);
        resources.store(List.of(new DeploymentLogResource(kind, key, "\"excerpt-it\"", content, content.length,
                Instant.now())));
    }

    private void deployment(String externalId, String state, Instant startedAt, String environment, String version) {
        deployments.store(new DeploymentLogDeployment(externalId, DAY, "sha256:" + externalId, "orders", "orders-api",
                environment, startedAt, """
                {"externalId": "%s", "kind": "DEPLOYMENT", "state": "%s", "startedAt": "%s",
                 "system": "orders", "component": "orders-api", "environment": "%s", "version": {"name": "%s"}}
                """.formatted(externalId, state, startedAt, environment, version)
                .getBytes(StandardCharsets.UTF_8)), Instant.now());
    }

    private static String inOwnZone(Instant time) {
        return time.atZone(ZoneId.systemDefault()).toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }
}
