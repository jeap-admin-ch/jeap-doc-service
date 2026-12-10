package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDay;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDayContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDeployment;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogDeploymentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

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
        assertThat(deployments.find("replace-1")).get().satisfies(stored -> {
            assertThat(stored.day()).isEqualTo(day);
            assertThat(stored.system()).isEqualTo("orders");
            assertThat(stored.etag()).isEqualTo("sha256:replace-1");
            assertThat(new String(stored.content(), StandardCharsets.UTF_8)).isEqualTo("{\"id\":\"replace-1\"}");
        });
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
