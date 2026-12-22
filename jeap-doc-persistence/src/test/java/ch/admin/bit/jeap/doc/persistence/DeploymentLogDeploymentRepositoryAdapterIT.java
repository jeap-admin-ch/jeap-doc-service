package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogActivity;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDay;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDayContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository.ComponentOfSystem;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The deployments and days of the deployment-log import against a real PostgreSQL.
 * <p>
 * Every test uses days of its own, far from the others: the database is shared by the classes of this module.
 */
class DeploymentLogDeploymentRepositoryAdapterIT extends PostgresTestContainerBase {

    private static final Instant IMPORTED_AT = Instant.parse("2026-12-10T08:00:00Z");

    @Autowired
    private DeploymentLogDeploymentRepository deployments;

    @Test
    void replaceDay_thenTheDayAndItsDeploymentsAreStored() {
        LocalDate day = LocalDate.parse("2001-01-10");

        deployments.replaceDay(content(day, "\"sha256:d1\"", "replace-1", "replace-2"), IMPORTED_AT);

        assertThat(deployments.days(day)).first().isEqualTo(new DeploymentLogDay(day, "\"sha256:d1\"", 2));
        assertThat(deployments.find("replace-1")).contains(deployment("replace-1", day));
        assertThat(deployments.etagOf("replace-2")).contains("sha256:replace-2");
    }

    @Test
    void replaceDay_whenADeploymentIsNoLongerListed_thenItIsRemoved() {
        LocalDate day = LocalDate.parse("2001-02-10");
        deployments.replaceDay(content(day, "\"sha256:a\"", "removed-1", "removed-2"), IMPORTED_AT);

        deployments.replaceDay(content(day, "\"sha256:b\"", "removed-2"), IMPORTED_AT);

        assertThat(deployments.find("removed-1")).isEmpty();
        assertThat(deployments.find("removed-2")).isPresent();
        assertThat(deployments.days(day)).first().isEqualTo(new DeploymentLogDay(day, "\"sha256:b\"", 1));
    }

    /** A deployment a webhook call stored under the wrong day must not make the day's replacement collide. */
    @Test
    void replaceDay_whenADeploymentIsStoredUnderAnotherDay_thenItMovesRatherThanCollides() {
        LocalDate wrong = LocalDate.parse("2001-03-10");
        LocalDate right = LocalDate.parse("2001-03-11");
        deployments.store(deployment("moved-1", wrong), IMPORTED_AT);

        deployments.replaceDay(content(right, "\"sha256:r\"", "moved-1"), IMPORTED_AT);

        assertThat(deployments.find("moved-1")).get().extracting(DeploymentLogDeployment::day).isEqualTo(right);
    }

    @Test
    void store_whenTheDayIsNotStored_thenItIsCreatedStale() {
        LocalDate day = LocalDate.parse("2001-04-10");

        deployments.store(deployment("stored-1", day), IMPORTED_AT);

        assertThat(deployments.days(day)).first().isEqualTo(new DeploymentLogDay(day, null, 1));
        assertThat(deployments.find("stored-1")).isPresent();
    }

    @Test
    void store_whenAlreadyStored_thenItIsReplacedRatherThanDuplicated() {
        LocalDate day = LocalDate.parse("2001-05-10");
        deployments.replaceDay(content(day, "\"sha256:x\"", "again-1"), IMPORTED_AT);

        deployments.store(new DeploymentLogDeployment("again-1", day, "sha256:newer", "orders", "orders-api", "PROD",
                day.atStartOfDay().toInstant(java.time.ZoneOffset.UTC), "{\"newer\":true}".getBytes(
                StandardCharsets.UTF_8)), IMPORTED_AT);

        assertThat(deployments.etagOf("again-1")).contains("sha256:newer");
        assertThat(deployments.days(day)).first().extracting(DeploymentLogDay::deploymentCount).isEqualTo(1);
    }

    @Test
    void markDayStale_thenTheTagIsForgottenAndTheDeploymentsKept() {
        LocalDate day = LocalDate.parse("2001-06-10");
        deployments.replaceDay(content(day, "\"sha256:s\"", "stale-1"), IMPORTED_AT);

        deployments.markDayStale(day);
        deployments.markDayStale(LocalDate.parse("2001-06-11"));

        assertThat(deployments.days(day)).first().isEqualTo(new DeploymentLogDay(day, null, 1));
        assertThat(deployments.days(LocalDate.parse("2001-06-11")))
                .noneMatch(stored -> stored.day().equals(LocalDate.parse("2001-06-11")));
    }

    @Test
    void removeDays_thenTheDaysGoWithTheirDeploymentsAndOthersStay() {
        LocalDate gone = LocalDate.parse("2001-07-10");
        LocalDate kept = LocalDate.parse("2001-07-11");
        deployments.replaceDay(content(gone, "\"sha256:g\"", "gone-1"), IMPORTED_AT);
        deployments.replaceDay(content(kept, "\"sha256:k\"", "kept-1"), IMPORTED_AT);

        deployments.removeDays(List.of(gone));

        assertThat(deployments.find("gone-1")).isEmpty();
        assertThat(deployments.find("kept-1")).isPresent();
        assertThat(deployments.days(gone)).extracting(DeploymentLogDay::day).contains(kept).doesNotContain(gone);
    }

    @Test
    void confirmDay_thenTheDayKeepsItsTag() {
        LocalDate day = LocalDate.parse("2001-08-10");
        deployments.replaceDay(content(day, "\"sha256:c\"", "confirmed-1"), IMPORTED_AT);

        deployments.confirmDay(day, IMPORTED_AT.plusSeconds(3600));

        assertThat(deployments.days(day)).first().extracting(DeploymentLogDay::etag).isEqualTo("\"sha256:c\"");
    }

    @Test
    void days_whenFromIsGiven_thenEarlierDaysAreLeftOut() {
        LocalDate early = LocalDate.parse("2001-09-10");
        LocalDate late = LocalDate.parse("2001-09-20");
        deployments.replaceDay(content(early, "\"sha256:e\"", "early-1"), IMPORTED_AT);
        deployments.replaceDay(content(late, "\"sha256:l\"", "late-1"), IMPORTED_AT);

        assertThat(deployments.days(LocalDate.parse("2001-09-15"))).extracting(DeploymentLogDay::day)
                .contains(late).doesNotContain(early);
        assertThat(deployments.days(null)).extracting(DeploymentLogDay::day).contains(early, late);
    }

    /** Matched by system ignoring case, on the one environment, from the given start, the newest first. */
    @Test
    void latestOfSystem_thenTheNewestDeploymentsOfTheSystemOnTheEnvironment() {
        Instant since = Instant.parse("2002-01-10T00:00:00Z");
        store(subject("latest-1", "Shipping-L", "REF-L", since.minusSeconds(60)),
                subject("latest-2", "shipping-l", "REF-L", since.plusSeconds(60)),
                subject("latest-3", "shipping-l", "REF-L", since.plusSeconds(120)),
                subject("latest-4", "shipping-l", "REF-L", since.plusSeconds(180)),
                subject("latest-5", "shipping-l", "PROD-L", since.plusSeconds(240)),
                subject("latest-6", "billing-l", "REF-L", since.plusSeconds(300)));

        assertThat(deployments.latestOfSystem("SHIPPING-L", "REF-L", since, 2))
                .extracting(DeploymentLogDeployment::externalId).containsExactly("latest-4", "latest-3");
        assertThat(deployments.latestOfSystem("shipping-l", "REF-L", since, 10))
                .extracting(DeploymentLogDeployment::externalId)
                .containsExactly("latest-4", "latest-3", "latest-2");
    }

    @Test
    void latestOnEnvironment_thenTheNewestDeploymentsOfEverySystemThere() {
        Instant since = Instant.parse("2002-02-10T00:00:00Z");
        store(subject("stage-1", "shipping-s", "ABN-S", since.plusSeconds(60)),
                subject("stage-2", "billing-s", "ABN-S", since.plusSeconds(120)),
                subject("stage-3", "billing-s", "DEV-S", since.plusSeconds(180)),
                subject("stage-4", "billing-s", "ABN-S", since.minusSeconds(1)));

        assertThat(deployments.latestOnEnvironment("ABN-S", since, 10))
                .extracting(DeploymentLogDeployment::externalId).containsExactly("stage-2", "stage-1");
        assertThat(deployments.latestOnEnvironment("ABN-S", since, 1))
                .extracting(DeploymentLogDeployment::externalId).containsExactly("stage-2");
    }

    /** Counted as the list is drawn: on the one environment, ignoring case, from the same moment. */
    @Test
    void countOnEnvironment_thenTheDeploymentsTheListIsDrawnFrom() {
        Instant since = Instant.parse("2002-03-10T00:00:00Z");
        store(subject("count-1", "shipping-c", "ABN-C", since.plusSeconds(60)),
                subject("count-2", "billing-c", "abn-c", since.plusSeconds(120)),
                subject("count-3", "billing-c", "DEV-C", since.plusSeconds(180)),
                subject("count-4", "billing-c", "ABN-C", since.minusSeconds(1)),
                subject("count-5", "billing-c", "ABN-C", since));

        assertThat(deployments.countOnEnvironment("ABN-C", since))
                .describedAs("one that started at the moment counts, as it is listed").isEqualTo(3);
        assertThat(deployments.countOnEnvironment("QA-C", since)).isZero();
    }

    /**
     * The page plan matches an environment ignoring case, so a deployment stored under another case than the stage
     * it is counted for must be in both lists of that stage, or it is counted and shown nowhere.
     */
    @Test
    void latestLists_whenTheEnvironmentIsStoredInAnotherCase_thenBothListItsDeployments() {
        Instant since = Instant.parse("2002-02-20T00:00:00Z");
        store(subject("case-1", "shipping-c", "prod-c", since.plusSeconds(60)),
                subject("case-2", "shipping-c", "PROD-C", since.plusSeconds(120)),
                subject("case-3", "shipping-c", "Prod-C", since.plusSeconds(180)),
                subject("case-4", "shipping-c", "REF-C", since.plusSeconds(240)));

        assertThat(deployments.latestOfSystem("Shipping-C", "PROD-C", since, 10))
                .extracting(DeploymentLogDeployment::externalId).containsExactly("case-3", "case-2", "case-1");
        assertThat(deployments.latestOnEnvironment("PROD-C", since, 10))
                .extracting(DeploymentLogDeployment::externalId).containsExactly("case-3", "case-2", "case-1");
        assertThat(deployments.latestOnEnvironment("prod-c", since, 2))
                .extracting(DeploymentLogDeployment::externalId).containsExactly("case-3", "case-2");
    }

    /**
     * At most so many of each component, whatever system or environment, the newest first. The component is matched
     * ignoring case, on both sides.
     */
    @Test
    void latestOfComponents_thenTheNewestOfEachComponentOfItsSystem() {
        Instant at = Instant.parse("2002-02-25T00:00:00Z");
        store(component("excerpt-1", "Orders-X", "orders-x-api", "DEV-X", at),
                component("excerpt-2", "orders-x", "orders-x-api", "REF-X", at.plusSeconds(60)),
                component("excerpt-3", "orders-x", "Orders-X-API", "PROD-X", at.plusSeconds(120)),
                component("excerpt-4", "orders-x", "orders-x-web", "PROD-X", at.plusSeconds(30)),
                component("excerpt-5", "orders-x", "orders-x-web", "DEV-X", at.plusSeconds(90)),
                component("excerpt-6", "orders-x", "orders-x-batch", "DEV-X", at.plusSeconds(180)),
                // The same name in another system is another component.
                component("excerpt-7", "shipping-x", "orders-x-api", "PROD-X", at.plusSeconds(240)));

        assertThat(deployments.latestOfComponents(List.of(new ComponentOfSystem("ORDERS-X", "ORDERS-X-API"),
                        new ComponentOfSystem("orders-x", "orders-x-web")), 2))
                .extracting(DeploymentLogDeployment::externalId)
                .containsExactly("excerpt-3", "excerpt-5", "excerpt-2", "excerpt-4");
        // A pair named twice, in another case, still ranks each deployment once.
        assertThat(deployments.latestOfComponents(List.of(new ComponentOfSystem("orders-x", "orders-x-api"),
                        new ComponentOfSystem("Orders-X", "Orders-X-Api")), 3))
                .extracting(DeploymentLogDeployment::externalId)
                .containsExactly("excerpt-3", "excerpt-2", "excerpt-1");
        assertThat(deployments.latestOfComponents(List.of(new ComponentOfSystem("shipping-x", "orders-x-api")), 5))
                .extracting(DeploymentLogDeployment::externalId)
                .containsExactly("excerpt-7");
        assertThat(deployments.latestOfComponents(List.of(), 5)).isEmpty();
    }

    @Test
    void activitySince_thenTheDeploymentsAreCountedPerComponentAndEnvironment() {
        Instant since = Instant.parse("2002-03-10T00:00:00Z");
        store(subject("activity-1", "shipping-a", "REF-A", since),
                subject("activity-2", "shipping-a", "REF-A", since.plusSeconds(60)),
                subject("activity-3", "shipping-a", "PROD-A", since.plusSeconds(60)),
                subject("activity-4", "shipping-a", "PROD-A", since.minusSeconds(60)));

        assertThat(deployments.activitySince(since))
                .filteredOn(activity -> activity.system().equals("shipping-a"))
                .containsExactlyInAnyOrder(
                        new DeploymentLogActivity("shipping-a", "shipping-a-api", "REF-A", 2),
                        new DeploymentLogActivity("shipping-a", "shipping-a-api", "PROD-A", 1));
    }

    @Test
    void startedAtOf_thenTheStartOfEveryStoredDeploymentFromTheGivenMoment() {
        Instant since = Instant.parse("2002-04-10T00:00:00Z");
        store(subject("started-1", "shipping-t", "REF-T", since),
                subject("started-2", "shipping-t", "REF-T", since.minusSeconds(1)));

        assertThat(deployments.startedAtOf(List.of("started-1", "started-2", "started-unknown"), since))
                .isEqualTo(Map.of("started-1", since));
    }

    @Test
    void findAll_thenTheStoredOnesOfTheIdentifiers() {
        Instant at = Instant.parse("2002-05-10T00:00:00Z");
        store(subject("found-1", "shipping-f", "REF-F", at), subject("found-2", "shipping-f", "REF-F", at));

        assertThat(deployments.findAll(List.of("found-1", "found-2", "found-1", "found-unknown")))
                .extracting(DeploymentLogDeployment::externalId).containsExactlyInAnyOrder("found-1", "found-2");
    }

    private void store(DeploymentLogDeployment... stored) {
        for (DeploymentLogDeployment deployment : stored) {
            deployments.store(deployment, IMPORTED_AT);
        }
    }

    private static DeploymentLogDeployment subject(String externalId, String system, String environment,
                                                   Instant startedAt) {
        return new DeploymentLogDeployment(externalId, LocalDate.ofInstant(startedAt, java.time.ZoneOffset.UTC),
                "sha256:" + externalId, system, system.toLowerCase(java.util.Locale.ROOT) + "-api", environment,
                startedAt, "{\"id\":\"%s\"}".formatted(externalId).getBytes(StandardCharsets.UTF_8));
    }

    private static DeploymentLogDeployment component(String externalId, String system, String component,
                                                     String environment, Instant startedAt) {
        return new DeploymentLogDeployment(externalId, LocalDate.ofInstant(startedAt, java.time.ZoneOffset.UTC),
                "sha256:" + externalId, system, component, environment, startedAt,
                "{\"id\":\"%s\"}".formatted(externalId).getBytes(StandardCharsets.UTF_8));
    }

    private static DeploymentLogDayContent content(LocalDate day, String etag, String... externalIds) {
        return new DeploymentLogDayContent(day, etag,
                java.util.Arrays.stream(externalIds).map(id -> deployment(id, day)).toList());
    }

    private static DeploymentLogDeployment deployment(String externalId, LocalDate day) {
        return new DeploymentLogDeployment(externalId, day, "sha256:" + externalId, "orders", "orders-api", "PROD",
                day.atTime(10, 0).toInstant(java.time.ZoneOffset.UTC),
                "{\"id\":\"%s\"}".formatted(externalId).getBytes(StandardCharsets.UTF_8));
    }
}
