package ch.admin.bit.jeap.doc.deploymentlog;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogCurrentState;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDetails;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDrift;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEntry;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEnvironments;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssueLink;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssues;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSystems;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogVersionFlows;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The stored {@code /docs-api} bodies, read into what the pages are written from. Unknown fields are ignored,
 * and an odd value is unknown rather than a reason to leave out its whole body.
 */
class DeploymentLogResourceContentAdapterTest {

    private final DeploymentLogResourceContentAdapter content =
            new DeploymentLogResourceContentAdapter(JsonMapper.builder().build());

    @Test
    void environments_thenInStagingOrderWithTheirMarkings() {
        DeploymentLogEnvironments environments = content.environments(bytes("""
                {"environments": [
                   {"name": "PROD", "stagingOrder": 3, "development": false, "productive": true, "future": 1},
                   {"name": "DEV", "stagingOrder": 1, "development": true, "productive": false},
                   {"name": "REF", "stagingOrder": 2},
                   {"name": " "}],
                 "versionFlowStart": "DEV", "versionFlowEnd": "PROD"}
                """)).orElseThrow();

        assertThat(environments.environments()).containsExactly(
                new DeploymentLogEnvironments.Environment("DEV", 1, true, false),
                new DeploymentLogEnvironments.Environment("REF", 2, false, false),
                new DeploymentLogEnvironments.Environment("PROD", 3, false, true));
        assertThat(environments.versionFlowStart()).isEqualTo("DEV");
        assertThat(environments.versionFlowEnd()).isEqualTo("PROD");
    }

    @Test
    void systems_thenEverySystemWithItsGroupAliasesAndComponents() {
        DeploymentLogSystems systems = content.systems(bytes("""
                {"systems": [{"name": "Shipping", "group": "Logistics", "aliases": ["ship"],
                              "components": [{"name": "shipping-api", "active": true}, {"name": "shipping-ui"}]},
                             {"components": []}]}
                """)).orElseThrow();

        assertThat(systems.systems()).containsExactly(new DeploymentLogSystems.SystemEntry("Shipping", "Logistics",
                List.of("ship"), List.of(new DeploymentLogSystems.ComponentEntry("shipping-api", true),
                new DeploymentLogSystems.ComponentEntry("shipping-ui", null))));
    }

    @Test
    void currentState_thenEveryCellWithItsTimeAndDrift() {
        DeploymentLogCurrentState state = content.currentState(bytes("""
                {"system": "Shipping", "components": [{"name": "shipping-api", "active": true, "environments": [
                   {"environment": "REF", "version": "1.2.0", "deployedAt": "2026-10-20T14:38:21+02:00",
                    "externalId": "shipping-api-ref-1", "drift": "LOWER_NEXT_STAGE"},
                   {"environment": "PROD", "version": "1.1.0", "deployedAt": "yesterday",
                    "externalId": "shipping-api-prod-1", "drift": "SOMETHING_NEW"}]}]}
                """)).orElseThrow();

        List<DeploymentLogCurrentState.Cell> cells = state.components().getFirst().environments();
        assertThat(cells.getFirst()).isEqualTo(new DeploymentLogCurrentState.Cell("REF", "1.2.0",
                Instant.parse("2026-10-20T12:38:21Z"), "shipping-api-ref-1", DeploymentLogDrift.LOWER_NEXT_STAGE));
        assertThat(cells.get(1).deployedAt()).describedAs("a time that does not parse is unknown").isNull();
        assertThat(cells.get(1).drift()).describedAs("a marking this service does not know is unknown").isNull();
        assertThat(cells.get(1).version()).isEqualTo("1.1.0");
    }

    @Test
    void versionFlows_thenEveryVersionWithItsLatencyIssuesAndDeployments() {
        DeploymentLogVersionFlows flows = content.versionFlows(bytes("""
                {"system": "Shipping", "components": [{"name": "shipping-api", "versions": [
                   {"name": "1.2.0", "latestDeploymentAt": "2026-10-20T14:38:21+02:00", "latency": "PT26H30M",
                    "jiraIssues": [{"key": "SHIP-7", "url": "https://jira.example.com/browse/SHIP-7"}],
                    "deployments": [{"externalId": "d1", "environment": "PROD",
                                     "startedAt": "2026-10-20T14:30:00+02:00", "state": "SUCCESS",
                                     "stagingType": "AD_HOC", "finalDeploymentEnvironments": ["PROD"]}]},
                   {"name": "1.1.0", "latency": "a while"}]}]}
                """)).orElseThrow();

        DeploymentLogVersionFlows.Version newest = flows.components().getFirst().versions().getFirst();
        assertThat(newest.latency()).isEqualTo(Duration.ofMinutes(26 * 60 + 30));
        assertThat(newest.jiraIssues()).containsExactly(
                new DeploymentLogJiraIssueLink("SHIP-7", "https://jira.example.com/browse/SHIP-7"));
        assertThat(newest.deployments()).containsExactly(new DeploymentLogVersionFlows.Deployment("d1", "PROD",
                Instant.parse("2026-10-20T12:30:00Z"), "SUCCESS", "AD_HOC", List.of("PROD")));
        assertThat(flows.components().getFirst().versions().get(1).latency()).isNull();
    }

    @Test
    void jiraProjects_thenTheKeys() {
        assertThat(content.jiraProjects(bytes("""
                {"projects": [{"key": "SHIP"}, {"key": "ORD", "name": "Orders"}, {}]}
                """))).contains(List.of("SHIP", "ORD"));
    }

    @Test
    void jiraIssues_thenEveryIssueWithItsStatusAndDeployments() {
        DeploymentLogJiraIssues issues = content.jiraIssues(bytes("""
                {"project": "SHIP", "issues": [
                   {"key": "SHIP-7", "url": "https://jira.example.com/browse/SHIP-7",
                    "status": {"reached": "REF", "failedHigher": "PROD"},
                    "latestDeployment": {"externalId": "d1", "startedAt": "2026-10-20T14:30:00+02:00"},
                    "deployments": ["d1", "d0"]},
                   {"key": "SHIP-8"}]}
                """)).orElseThrow();

        assertThat(issues.issues().getFirst()).isEqualTo(new DeploymentLogJiraIssues.Issue("SHIP-7",
                "https://jira.example.com/browse/SHIP-7", "REF", "PROD",
                new DeploymentLogJiraIssues.LatestDeployment("d1", Instant.parse("2026-10-20T12:30:00Z")),
                List.of("d1", "d0")));
        assertThat(issues.issues().get(1)).isEqualTo(new DeploymentLogJiraIssues.Issue("SHIP-8", null, null, null,
                null, List.of()));
    }

    /** A {@code null} inside a list is one odd value: it is left out, and the rest of the body is read. */
    @Test
    void read_whenAListHoldsANull_thenOnlyThatElementIsLeftOut() {
        assertThat(content.environments(bytes("""
                {"environments": [null, {"name": "PROD", "stagingOrder": 1}]}
                """)).orElseThrow().environments()).extracting(DeploymentLogEnvironments.Environment::name)
                .containsExactly("PROD");

        DeploymentLogSystems systems = content.systems(bytes("""
                {"systems": [null, {"name": "Shipping", "aliases": [null, "ship"],
                                    "components": [null, {"name": "shipping-api"}]}]}
                """)).orElseThrow();
        assertThat(systems.systems()).containsExactly(new DeploymentLogSystems.SystemEntry("Shipping", null,
                List.of("ship"), List.of(new DeploymentLogSystems.ComponentEntry("shipping-api", null))));

        DeploymentLogCurrentState state = content.currentState(bytes("""
                {"system": "Shipping", "components": [null, {"name": "shipping-api",
                   "environments": [null, {"environment": "PROD", "version": "1.0.0"}]}]}
                """)).orElseThrow();
        assertThat(state.components().getFirst().environments())
                .extracting(DeploymentLogCurrentState.Cell::environment).containsExactly("PROD");

        DeploymentLogVersionFlows flows = content.versionFlows(bytes("""
                {"system": "Shipping", "components": [null, {"name": "shipping-api", "versions": [null,
                   {"name": "1.2.0", "jiraIssues": [null, {"key": "SHIP-7"}],
                    "deployments": [null, {"externalId": "d1", "finalDeploymentEnvironments": [null, "PROD"]}]}]}]}
                """)).orElseThrow();
        DeploymentLogVersionFlows.Version version = flows.components().getFirst().versions().getFirst();
        assertThat(version.jiraIssues()).extracting(DeploymentLogJiraIssueLink::key).containsExactly("SHIP-7");
        assertThat(version.deployments()).singleElement()
                .satisfies(deployment -> assertThat(deployment.finalDeploymentEnvironments()).containsExactly("PROD"));

        assertThat(content.jiraProjects(bytes("""
                {"projects": [null, {"key": "SHIP"}]}
                """))).contains(List.of("SHIP"));

        DeploymentLogJiraIssues issues = content.jiraIssues(bytes("""
                {"project": "SHIP", "issues": [null, {"key": "SHIP-7", "deployments": [null, "d1"]}]}
                """)).orElseThrow();
        assertThat(issues.issues()).singleElement()
                .satisfies(issue -> assertThat(issue.deployments()).containsExactly("d1"));

        assertThat(content.entry(bytes("""
                {"externalId": "d1", "deploymentTypes": [null, "CODE"],
                 "changelog": {"jiraIssues": [null, {"key": "SHIP-7"}]}}
                """)).orElseThrow().jiraKeys()).containsExactly("SHIP-7");

        DeploymentLogDetails.Deployment details = content.details(bytes("""
                {"externalId": "d1", "links": [null, {"label": "Run", "url": "https://ci.example/1"}],
                 "buildJobLinks": [null], "changelog": {"jiraIssues": [null, {"key": "SHIP-7"}]}}
                """)).orElseThrow();
        assertThat(details.links()).containsExactly(new DeploymentLogDetails.Link("Run", "https://ci.example/1"));
        assertThat(details.buildJobLinks()).isEmpty();
        assertThat(details.changelog().jiraIssues()).extracting(DeploymentLogJiraIssueLink::key)
                .containsExactly("SHIP-7");
    }

    @Test
    void entry_thenWhatTheListsShowOfTheDeployment() {
        DeploymentLogEntry entry = content.entry(bytes("""
                {"externalId": "d1", "kind": "UNDEPLOYMENT", "state": "SUCCESS",
                 "startedAt": "2026-10-20T14:30:00+02:00", "endedAt": "2026-10-20T14:32:30+02:00",
                 "startedBy": "pipeline", "system": "Shipping", "component": "shipping-api", "environment": "PROD",
                 "deploymentTypes": ["CODE"], "version": {"name": "1.2.0", "committedAt": "2026-10-19"},
                 "changelog": {"jiraIssues": [{"key": "SHIP-7"}, {"url": "no key"}]}}
                """)).orElseThrow();

        assertThat(entry.undeployment()).isTrue();
        assertThat(entry.duration()).isEqualTo(Duration.ofSeconds(150));
        assertThat(entry.version()).isEqualTo("1.2.0");
        assertThat(entry.jiraKeys()).containsExactly("SHIP-7");
        assertThat(entry.deploymentTypes()).containsExactly("CODE");
    }

    /** The details page shows what the Confluence page of a deployment showed, and nothing else of the body. */
    @Test
    void details_thenTheFieldsOfTheDetailsPageAndNoOther() {
        DeploymentLogDetails.Deployment details = content.details(bytes("""
                {"externalId": "d1", "kind": "DEPLOYMENT", "state": "FAILURE", "message": "health check failed",
                 "startedAt": "2026-10-20T14:30:00+02:00", "endedAt": "2026-10-20T14:32:30+02:00",
                 "startedBy": "pipeline", "system": "Shipping", "component": "shipping-api", "environment": "PROD",
                 "sequence": "NEW", "deploymentTypes": ["CODE", null], "stagingType": "NEW",
                 "finalDeploymentEnvironments": ["PROD"], "references": ["internal"],
                 "version": {"name": "1.2.0", "committedAt": "2026-10-19T10:00:00+02:00",
                             "versionControlUrl": "https://git.example/shipping/commit/1",
                             "deploymentUnit": {"type": "DOCKER_IMAGE", "coordinates": "shipping-api:1.2.0",
                                                "artifactRepositoryUrl": "https://registry.example/shipping-api"}},
                 "target": {"type": "AWS", "url": "https://console.example", "details": "cluster: shipping"},
                 "remedyChange": {"id": "CHG-1", "url": null},
                 "links": [{"label": "Pipeline run", "url": "https://ci.example/run/1"}, {}],
                 "buildJobLinks": [{"label": "Build", "url": "https://ci.example/build/1"}],
                 "properties": {"region": "north", "replicas": 3, "nested": {"a": 1}, "nothing": null},
                 "changelog": {"comment": "two fixes", "comparedToVersion": "1.1.0",
                               "jiraIssues": [{"key": "SHIP-7", "url": "https://jira.example/browse/SHIP-7"},
                                              {"url": "no key"}]},
                 "addedLater": {"operator": "someone"}}
                """)).orElseThrow();

        assertThat(details).isEqualTo(new DeploymentLogDetails.Deployment("d1", "DEPLOYMENT", "FAILURE",
                "health check failed", Instant.parse("2026-10-20T12:30:00Z"), Instant.parse("2026-10-20T12:32:30Z"),
                "pipeline", "Shipping", "shipping-api", "PROD", "NEW", List.of("CODE"),
                new DeploymentLogDetails.Version("1.2.0", "https://git.example/shipping/commit/1",
                        new DeploymentLogDetails.DeploymentUnit("DOCKER_IMAGE", "shipping-api:1.2.0",
                                "https://registry.example/shipping-api")),
                new DeploymentLogDetails.Target("AWS", "https://console.example", "cluster: shipping"),
                new DeploymentLogDetails.RemedyChange("CHG-1", null),
                List.of(new DeploymentLogDetails.Link("Pipeline run", "https://ci.example/run/1")),
                List.of(new DeploymentLogDetails.Link("Build", "https://ci.example/build/1")),
                Map.of("region", "north", "replicas", "3"),
                new DeploymentLogDetails.Changelog("two fixes", "1.1.0",
                        List.of(new DeploymentLogJiraIssueLink("SHIP-7", "https://jira.example/browse/SHIP-7")))));
    }

    @Test
    void details_whenTheOptionalPartsAreMissing_thenNullOrEmpty() {
        DeploymentLogDetails.Deployment details = content.details(bytes("""
                {"externalId": "d2", "kind": "UNDEPLOYMENT", "startedAt": "not a time", "remedyChange": {"id": ""}}
                """)).orElseThrow();

        assertThat(details.startedAt()).isNull();
        assertThat(details.version()).isNull();
        assertThat(details.remedyChange()).isNull();
        assertThat(details.changelog()).isNull();
        assertThat(details.links()).isEmpty();
        assertThat(details.properties()).isEmpty();
    }

    /** One unreadable body is left out of the site; the build goes on. */
    @Test
    void read_whenTheBodyIsNotJson_thenNothingRatherThanAFailure() {
        assertThat(content.systems(bytes("<html>"))).isEmpty();
        assertThat(content.entry(null)).isEmpty();
        assertThat(content.details(bytes("[]"))).isEmpty();
        assertThat(content.environments(bytes("null"))).isEmpty();
    }

    private static byte[] bytes(String json) {
        return json.getBytes(StandardCharsets.UTF_8);
    }
}
