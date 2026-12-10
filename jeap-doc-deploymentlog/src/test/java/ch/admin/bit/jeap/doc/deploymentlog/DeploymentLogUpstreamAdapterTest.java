package ch.admin.bit.jeap.doc.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDayContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDayEntry;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResource;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceKind;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogResourceRef;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUnavailableException;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream.Fetch;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The Deployment Log Service's {@code /docs-api} against a real HTTP server.
 */
class DeploymentLogUpstreamAdapterTest {

    private static final Instant NOW = Instant.parse("2026-12-10T08:45:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final LocalDate DAY = LocalDate.parse("2026-10-20");

    private WireMockServer deploymentLog;
    private DeploymentLogUpstreamAdapter upstream;
    private final DeploymentLogProperties properties = new DeploymentLogProperties();

    @BeforeEach
    void setUp() {
        // Gzip off: wiremock appends "--gzip" to a compressed entity tag, and these tests are about the tag
        // arriving verbatim.
        deploymentLog = new WireMockServer(options().dynamicPort().gzipDisabled(true));
        deploymentLog.start();
        upstream = new DeploymentLogUpstreamAdapter(TestClients.of(deploymentLog.baseUrl()), properties, CLOCK);
    }

    @AfterEach
    void tearDown() {
        deploymentLog.stop();
    }

    @Test
    void isConfigured_whenNoUrlIsSet_thenFalse() {
        DeploymentLogUpstreamAdapter unconfigured = new DeploymentLogUpstreamAdapter(TestClients.of(null),
                properties, CLOCK);

        assertThat(unconfigured.isConfigured()).isFalse();
        assertThatThrownBy(() -> unconfigured.days(null)).isInstanceOf(DeploymentLogUnavailableException.class);
    }

    @Test
    void resource_whenTheConfiguredUrlHasAPath_thenTheRequestIsMadeBelowIt() {
        stub("/deploymentlog/docs-api/environments", "{\"environments\":[]}", "\"sha256:env\"");
        DeploymentLogUpstreamAdapter underAPath = new DeploymentLogUpstreamAdapter(
                TestClients.of(deploymentLog.baseUrl() + "/deploymentlog/"), properties, CLOCK);

        assertThat(underAPath.resource(DeploymentLogResourceKind.ENVIRONMENTS, null, null))
                .isInstanceOf(Fetch.Stored.class);
    }

    @Test
    void resource_thenTheBodyIsStoredAsItArrivedWithTheTagOfTheHeader() {
        stub("/docs-api/systems/orders/version-flows", "{\"system\":\"orders\",\"components\":[]}",
                "\"sha256:flows\"");

        Fetch<DeploymentLogResource> answer = upstream.resource(DeploymentLogResourceKind.VERSION_FLOWS, "orders",
                null);

        assertThat(answer).isInstanceOfSatisfying(Fetch.Stored.class, stored -> {
            DeploymentLogResource resource = (DeploymentLogResource) stored.value();
            assertThat(resource.kind()).isEqualTo(DeploymentLogResourceKind.VERSION_FLOWS);
            assertThat(resource.key()).isEqualTo("orders");
            assertThat(resource.etag()).isEqualTo("\"sha256:flows\"");
            assertThat(new String(resource.content(), StandardCharsets.UTF_8))
                    .isEqualTo("{\"system\":\"orders\",\"components\":[]}");
            assertThat(resource.sizeInBytes()).isEqualTo(resource.content().length);
            assertThat(resource.importedAt()).isEqualTo(NOW);
        });
    }

    @Test
    void resource_thenTheStoredTagIsSentBackVerbatimWithItsQuotes() {
        deploymentLog.stubFor(get(urlEqualTo("/docs-api/systems/orders/current-state"))
                .willReturn(aResponse().withStatus(304)));

        Fetch<DeploymentLogResource> answer = upstream.resource(DeploymentLogResourceKind.CURRENT_STATE, "orders",
                "\"sha256:state\"");

        assertThat(answer).isInstanceOf(Fetch.Unchanged.class);
        deploymentLog.verify(getRequestedFor(urlEqualTo("/docs-api/systems/orders/current-state"))
                .withHeader("If-None-Match", equalTo("\"sha256:state\"")));
    }

    @Test
    void resource_whenNoTagIsKnown_thenNoConditionalHeaderIsSent() {
        stub("/docs-api/jira-projects/SHOP/issues", "{\"project\":\"SHOP\",\"issues\":[]}", "\"sha256:issues\"");

        upstream.resource(DeploymentLogResourceKind.JIRA_ISSUES, "SHOP", null);

        deploymentLog.verify(getRequestedFor(urlEqualTo("/docs-api/jira-projects/SHOP/issues"))
                .withHeader("If-None-Match", absent()));
    }

    @Test
    void resource_whenTheNameHasASpace_thenItIsEncoded() {
        stub("/docs-api/systems/order%20fulfilment/current-state", "{}", "\"sha256:x\"");

        assertThat(upstream.resource(DeploymentLogResourceKind.CURRENT_STATE, "order fulfilment", null))
                .isInstanceOf(Fetch.Stored.class);
    }

    @Test
    void resource_whenNotFound_thenGone() {
        problem("/docs-api/systems/renamed/current-state", 404);

        assertThat(upstream.resource(DeploymentLogResourceKind.CURRENT_STATE, "renamed", null))
                .isInstanceOf(Fetch.Gone.class);
    }

    @Test
    void resource_whenTheServerFails_thenItIsUnavailable() {
        problem("/docs-api/environments", 500);

        assertThatThrownBy(() -> upstream.resource(DeploymentLogResourceKind.ENVIRONMENTS, null, null))
                .isInstanceOf(DeploymentLogUnavailableException.class)
                .hasMessageContaining(deploymentLog.baseUrl());
    }

    @Test
    void resource_whenForbidden_thenItIsUnavailable() {
        deploymentLog.stubFor(get(urlEqualTo("/docs-api/environments")).willReturn(aResponse().withStatus(403)));

        assertThatThrownBy(() -> upstream.resource(DeploymentLogResourceKind.ENVIRONMENTS, null, null))
                .isInstanceOf(DeploymentLogUnavailableException.class);
    }

    @Test
    void resource_whenTheAnswerHasNoTag_thenItIsSkipped() {
        stub("/docs-api/environments", "{\"environments\":[]}", null);

        assertThat(upstream.resource(DeploymentLogResourceKind.ENVIRONMENTS, null, null))
                .isInstanceOfSatisfying(Fetch.Skipped.class,
                        skipped -> assertThat(skipped.reason()).contains("entity tag"));
    }

    @Test
    void resource_whenTheUpstreamRedirects_thenItIsNotFollowedAndSkipped() {
        deploymentLog.stubFor(get(urlEqualTo("/docs-api/environments")).willReturn(aResponse().withStatus(302)
                .withHeader("Location", "https://elsewhere.example.com/environments")));

        assertThat(upstream.resource(DeploymentLogResourceKind.ENVIRONMENTS, null, null))
                .isInstanceOfSatisfying(Fetch.Skipped.class,
                        skipped -> assertThat(skipped.reason()).contains("elsewhere.example.com"));
    }

    @Test
    void resource_whenTheBodyIsLargerThanTheCap_thenItIsSkipped() {
        properties.setMaxResourceSize(DataSize.ofBytes(10));
        stub("/docs-api/environments", "{\"environments\":[\"far more than ten bytes\"]}", "\"sha256:env\"");

        assertThat(upstream.resource(DeploymentLogResourceKind.ENVIRONMENTS, null, null))
                .isInstanceOfSatisfying(Fetch.Skipped.class,
                        skipped -> assertThat(skipped.reason()).contains("10B"));
    }

    @Test
    void entriesOf_whenTheSystemsIndex_thenEverySystemListsItsTwoResources() {
        DeploymentLogResource index = index(DeploymentLogResourceKind.SYSTEMS_INDEX, """
                {"systems":[{"name":"orders","group":null,"aliases":["ordering"],"components":[],
                  "currentState":{"etag":"sha256:s1","contentUrl":"/docs-api/systems/orders/current-state"},
                  "versionFlows":{"etag":"sha256:f1","contentUrl":"/docs-api/systems/orders/version-flows"}}]}""");

        assertThat(upstream.entriesOf(index)).containsExactly(
                new DeploymentLogResourceRef(DeploymentLogResourceKind.CURRENT_STATE, "orders", "sha256:s1"),
                new DeploymentLogResourceRef(DeploymentLogResourceKind.VERSION_FLOWS, "orders", "sha256:f1"));
    }

    @Test
    void entriesOf_whenTheJiraProjectsIndex_thenEveryProjectListsItsIssues() {
        DeploymentLogResource index = index(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, """
                {"projects":[{"key":"SHOP","issues":2,"etag":"sha256:p1",
                              "contentUrl":"/docs-api/jira-projects/SHOP/issues"}]}""");

        assertThat(upstream.entriesOf(index)).containsExactly(
                new DeploymentLogResourceRef(DeploymentLogResourceKind.JIRA_ISSUES, "SHOP", "sha256:p1"));
    }

    @Test
    void entriesOf_whenOneSystemHasNoTag_thenTheWholeIndexIsRefused() {
        DeploymentLogResource index = index(DeploymentLogResourceKind.SYSTEMS_INDEX, """
                {"systems":[{"name":"orders","currentState":{"etag":"sha256:s1"},"versionFlows":{"etag":null}}]}""");

        assertThatThrownBy(() -> upstream.entriesOf(index)).isInstanceOf(DeploymentLogUnavailableException.class)
                .hasMessageContaining("withdrawn");
    }

    @Test
    void entriesOf_whenTheIndexHasNoList_thenItIsRefusedRatherThanReadAsEmpty() {
        DeploymentLogResource index = index(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, "{}");

        assertThatThrownBy(() -> upstream.entriesOf(index)).isInstanceOf(DeploymentLogUnavailableException.class);
    }

    @Test
    void entriesOf_whenTheIndexIsNotJson_thenItIsUnavailable() {
        DeploymentLogResource index = index(DeploymentLogResourceKind.SYSTEMS_INDEX, "<html>");

        assertThatThrownBy(() -> upstream.entriesOf(index)).isInstanceOf(DeploymentLogUnavailableException.class)
                .hasMessageContaining("JSON");
    }

    @Test
    void days_thenTheFirstDayIsAskedForAndEveryEntryIsRead() {
        stub("/docs-api/deployment-days?from=2026-09-11", """
                {"days":[{"day":"2026-10-20","deployments":14,"etag":"sha256:d1",
                          "contentUrl":"/docs-api/deployment-days/2026-10-20"},
                         {"day":"2026-10-21","deployments":3,"etag":null}]}""", "\"sha256:days\"");

        List<DeploymentLogDayEntry> days = upstream.days(LocalDate.parse("2026-09-11"));

        assertThat(days).containsExactly(
                new DeploymentLogDayEntry(DAY, 14, "sha256:d1"),
                new DeploymentLogDayEntry(LocalDate.parse("2026-10-21"), 3, null));
    }

    @Test
    void days_whenTheCountIsMissingOrNull_thenItRemainsDistinctFromZero() {
        stub("/docs-api/deployment-days", """
                {"days":[{"day":"2026-10-20"},{"day":"2026-10-21","deployments":null},
                         {"day":"2026-10-22","deployments":0}]}""", "\"sha256:days\"");

        assertThat(upstream.days(null)).extracting(DeploymentLogDayEntry::deployments)
                .containsExactly(null, null, 0);
    }

    @Test
    void days_whenNoFirstDay_thenEveryDayIsAskedFor() {
        stub("/docs-api/deployment-days", "{\"days\":[]}", "\"sha256:days\"");

        assertThat(upstream.days(null)).isEmpty();
        deploymentLog.verify(getRequestedFor(urlEqualTo("/docs-api/deployment-days")));
    }

    @Test
    void days_whenTheIndexHasNoList_thenItIsUnavailable() {
        stub("/docs-api/deployment-days", "{}", "\"sha256:days\"");

        assertThatThrownBy(() -> upstream.days(null)).isInstanceOf(DeploymentLogUnavailableException.class);
    }

    @Test
    void day_thenEveryDeploymentIsReadWithItsKeysAndItsOwnPayload() {
        stub("/docs-api/deployment-days/2026-10-20", """
                {"day":"2026-10-20","deployments":[%s,%s]}"""
                .formatted(deployment("orders-api-PROD-41", "2026-10-20T00:30:00+02:00"),
                        deployment("orders-api-PROD-42", "2026-10-20T16:12:00+02:00")), "\"sha256:day\"");

        Fetch<DeploymentLogDayContent> answer = upstream.day(DAY, null);

        assertThat(answer).isInstanceOfSatisfying(Fetch.Stored.class, stored -> {
            DeploymentLogDayContent day = (DeploymentLogDayContent) stored.value();
            assertThat(day.day()).isEqualTo(DAY);
            assertThat(day.etag()).isEqualTo("\"sha256:day\"");
            assertThat(day.deployments()).extracting(DeploymentLogDeployment::externalId)
                    .containsExactly("orders-api-PROD-41", "orders-api-PROD-42");
            DeploymentLogDeployment first = day.deployments().getFirst();
            // Half past midnight in Zurich is the evening before in UTC; the day is the one it is listed under.
            assertThat(first.day()).isEqualTo(DAY);
            assertThat(first.startedAt()).isEqualTo(Instant.parse("2026-10-19T22:30:00Z"));
            assertThat(first.system()).isEqualTo("orders");
            assertThat(first.component()).isEqualTo("orders-api");
            assertThat(first.environment()).isEqualTo("PROD");
            assertThat(first.etag()).isEqualTo("sha256:orders-api-PROD-41");
            assertThat(new String(first.content(), StandardCharsets.UTF_8))
                    .startsWith("{\"externalId\":\"orders-api-PROD-41\"")
                    .contains("\"version\":{\"name\":\"1.0.0\"}");
        });
    }

    @Test
    void day_whenOneDeploymentHasNoIdentifier_thenTheDayIsSkippedRatherThanStoredWithoutIt() {
        stub("/docs-api/deployment-days/2026-10-20", """
                {"day":"2026-10-20","deployments":[%s,{"startedAt":"2026-10-20T10:00:00+02:00"}]}"""
                .formatted(deployment("orders-api-PROD-41", "2026-10-20T09:00:00+02:00")), "\"sha256:day\"");

        assertThat(upstream.day(DAY, null)).isInstanceOf(Fetch.Skipped.class);
    }

    @Test
    void day_whenADeploymentStartedOnAnotherDay_thenTheDayIsSkipped() {
        stub("/docs-api/deployment-days/2026-10-20", """
                {"day":"2026-10-20","deployments":[%s]}"""
                .formatted(deployment("orders-api-PROD-41", "2026-10-21T09:00:00+02:00")), "\"sha256:day\"");

        assertThat(upstream.day(DAY, null)).isInstanceOfSatisfying(Fetch.Skipped.class,
                skipped -> assertThat(skipped.reason()).contains("2026-10-21"));
    }

    @Test
    void day_whenNotModified_thenUnchanged() {
        deploymentLog.stubFor(get(urlEqualTo("/docs-api/deployment-days/2026-10-20"))
                .willReturn(aResponse().withStatus(304)));

        assertThat(upstream.day(DAY, "\"sha256:day\"")).isInstanceOf(Fetch.Unchanged.class);
        deploymentLog.verify(getRequestedFor(urlEqualTo("/docs-api/deployment-days/2026-10-20"))
                .withHeader("If-None-Match", equalTo("\"sha256:day\"")));
    }

    @Test
    void day_whenNotFound_thenGone() {
        problem("/docs-api/deployment-days/2026-10-20", 404);

        assertThat(upstream.day(DAY, "\"sha256:day\"")).isInstanceOf(Fetch.Gone.class);
    }

    @Test
    void deployment_thenTheBodyIsKeptAsItArrived() {
        String body = deployment("orders-api-PROD-41", "2026-10-20T16:12:00+02:00");
        stub("/docs-api/deployments/orders-api-PROD-41", body, "\"sha256:orders-api-PROD-41\"");

        assertThat(upstream.deployment("orders-api-PROD-41", null)).isInstanceOfSatisfying(Fetch.Stored.class,
                stored -> {
                    DeploymentLogDeployment deployment = (DeploymentLogDeployment) stored.value();
                    assertThat(deployment.externalId()).isEqualTo("orders-api-PROD-41");
                    assertThat(deployment.day()).isEqualTo(DAY);
                    assertThat(new String(deployment.content(), StandardCharsets.UTF_8)).isEqualTo(body);
                });
    }

    @Test
    void deployment_whenPayloadTagIsKnown_thenSendsQuotedValidator() {
        String path = "/docs-api/deployments/orders-api-PROD-41";
        deploymentLog.stubFor(get(urlEqualTo(path)).willReturn(aResponse().withStatus(304)));

        assertThat(upstream.deployment("orders-api-PROD-41", "sha256:known")).isInstanceOf(Fetch.Unchanged.class);
        deploymentLog.verify(getRequestedFor(urlEqualTo(path)).withHeader("If-None-Match", equalTo("\"sha256:known\"")));
    }

    @Test
    void deployment_whenNotYetThere_thenGone() {
        problem("/docs-api/deployments/orders-api-PROD-43", 404);

        assertThat(upstream.deployment("orders-api-PROD-43", null)).isInstanceOf(Fetch.Gone.class);
    }

    @Test
    void deployment_whenTheStartIsNotADateTime_thenItIsSkipped() {
        stub("/docs-api/deployments/orders-api-PROD-41", deployment("orders-api-PROD-41", "yesterday"),
                "\"sha256:x\"");

        assertThat(upstream.deployment("orders-api-PROD-41", null)).isInstanceOf(Fetch.Skipped.class);
    }

    private static String deployment(String externalId, String startedAt) {
        return ("{\"externalId\":\"%s\",\"kind\":\"DEPLOYMENT\",\"state\":\"SUCCESS\",\"startedAt\":\"%s\","
                + "\"system\":\"orders\",\"component\":\"orders-api\",\"environment\":\"PROD\","
                + "\"version\":{\"name\":\"1.0.0\"},\"etag\":\"sha256:%s\"}")
                .formatted(externalId, startedAt, externalId);
    }

    private static DeploymentLogResource index(DeploymentLogResourceKind kind, String body) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return new DeploymentLogResource(kind, null, "\"sha256:index\"", bytes, bytes.length, NOW);
    }

    private void problem(String path, int status) {
        deploymentLog.stubFor(get(urlEqualTo(path)).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"type\":\"about:blank\",\"status\":%d}".formatted(status))));
    }

    private void stub(String path, String body, String etag) {
        var response = aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(body);
        if (etag != null) {
            response = response.withHeader("ETag", etag);
        }
        deploymentLog.stubFor(get(urlEqualTo(path)).willReturn(response));
    }
}
