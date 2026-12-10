package ch.admin.bit.jeap.doc.domain.deploymentlog;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The paths of the deployment site, relative to its root. */
class DeploymentLogPathsTest {

    @Test
    void paths_thenEachPageHasItsOwn() {
        assertThat(DeploymentLogPaths.overview()).isEqualTo("/");
        assertThat(DeploymentLogPaths.system("orders")).isEqualTo("/systems/orders/");
        assertThat(DeploymentLogPaths.history("orders", "prod")).isEqualTo("/systems/orders/history/prod/");
        assertThat(DeploymentLogPaths.component("orders", "orders-api"))
                .isEqualTo("/systems/orders/components/orders-api/");
        assertThat(DeploymentLogPaths.stage("ref")).isEqualTo("/stages/ref/");
        assertThat(DeploymentLogPaths.project("ord")).isEqualTo("/changes/ord/");
        assertThat(DeploymentLogPaths.issue("ord", "ord-9")).isEqualTo("/changes/ord/ord-9/");
        assertThat(DeploymentLogPaths.details()).isEqualTo("/deployment/");
    }

    /** An external ID carries colons, dots and plus signs: all of it reaches the details page intact. */
    @Test
    void details_thenTheIdentifierIsEncodedAsAQueryParameter() {
        assertThat(DeploymentLogPaths.details("orders-api-prod-2026-10-20T12:33:05.803431Z"))
                .isEqualTo("/deployment/?id=orders-api-prod-2026-10-20T12%3A33%3A05.803431Z");
        assertThat(DeploymentLogPaths.details("a b+c/ä")).isEqualTo("/deployment/?id=a%20b%2Bc%2F%C3%A4");
    }

    @Test
    void relative_thenThePathWithoutItsLeadingSlash() {
        assertThat(DeploymentLogPaths.relative("/systems/orders/")).isEqualTo("systems/orders/");
        assertThat(DeploymentLogPaths.relative("systems/orders/")).isEqualTo("systems/orders/");
    }
}
