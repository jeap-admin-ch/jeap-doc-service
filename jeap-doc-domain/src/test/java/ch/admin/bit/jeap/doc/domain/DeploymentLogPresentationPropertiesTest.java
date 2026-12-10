package ch.admin.bit.jeap.doc.domain;

import org.junit.jupiter.api.Test;

import java.time.Period;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/** The display limits of the deployment site: refused at startup where they cannot be meant. */
class DeploymentLogPresentationPropertiesTest {

    @Test
    void check_withTheDefaults_thenNothingIsRefused() {
        assertThatCode(() -> new DeploymentLogPresentationProperties().check()).doesNotThrowAnyException();
    }

    /** What the Deployment Log Service keeps is the limit: nothing older can be shown. */
    @Test
    void check_whenTheTimeWindowIsLongerThanTwelveMonths_thenStartupIsRefused() {
        DeploymentLogPresentationProperties properties = new DeploymentLogPresentationProperties();
        properties.setMaxAge(Period.ofMonths(13));

        assertThatIllegalStateException().isThrownBy(properties::check)
                .withMessageContaining("jeap.doc.deploymentlog.presentation.max-age must be at most P12M");
    }

    /** Twelve months counted in days is not longer than twelve months. */
    @Test
    void check_whenThePeriodIsAYearInDays_thenNothingIsRefused() {
        DeploymentLogPresentationProperties properties = new DeploymentLogPresentationProperties();
        properties.setMaxAge(Period.ofDays(365));

        assertThatCode(properties::check).doesNotThrowAnyException();
    }

    @Test
    void check_whenAPeriodIsZeroOrNegative_thenStartupIsRefused() {
        DeploymentLogPresentationProperties zero = new DeploymentLogPresentationProperties();
        zero.getOverview().setMaxAge(Period.ZERO);
        DeploymentLogPresentationProperties negative = new DeploymentLogPresentationProperties();
        negative.getChanges().setActivityPeriod(Period.ofDays(-1));

        assertThatIllegalStateException().isThrownBy(zero::check).withMessageContaining("overview.max-age");
        assertThatIllegalStateException().isThrownBy(negative::check)
                .withMessageContaining("changes.activity-period");
    }

    @Test
    void check_whenALimitIsBelowOne_thenStartupIsRefused() {
        DeploymentLogPresentationProperties properties = new DeploymentLogPresentationProperties();
        properties.getFlow().setMaxDeploymentsPerVersion(0);

        assertThatIllegalStateException().isThrownBy(properties::check)
                .withMessageContaining("flow.max-deployments-per-version must be at least 1");
    }
}
