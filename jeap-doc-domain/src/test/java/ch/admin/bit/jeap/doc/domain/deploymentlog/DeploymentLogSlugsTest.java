package ch.admin.bit.jeap.doc.domain.deploymentlog;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The slugs of the deployment site: stable, unique within a list, and one for every name. */
class DeploymentLogSlugsTest {

    @Test
    void of_thenEveryNameHasItsSlugByItsFoldedName() {
        assertThat(DeploymentLogSlugs.of(List.of("Shipping Service", "orders")))
                .isEqualTo(Map.of("shipping service", "shipping-service", "orders", "orders"));
    }

    /** Unlike the governance site, a collision is numbered rather than left out: every system is documented. */
    @Test
    void of_whenTwoNamesHaveTheSameSlug_thenTheLaterInNaturalOrderIsNumbered() {
        Map<String, String> slugs = DeploymentLogSlugs.of(List.of("orders_api", "orders api", "orders-api"));

        assertThat(slugs.values()).containsExactlyInAnyOrder("orders-api", "orders-api-2", "orders-api-3");
        assertThat(DeploymentLogSlugs.of(List.of("orders-api", "orders api", "orders_api")))
                .describedAs("the order the names come in does not matter").isEqualTo(slugs);
    }

    @Test
    void of_whenNamesDifferOnlyInCase_thenTheyAreOneName() {
        assertThat(DeploymentLogSlugs.of(List.of("Orders", "ORDERS", " orders "))).isEqualTo(Map.of("orders", "orders"));
    }

    @Test
    void of_whenANameHasNoLetterOrDigit_thenItIsGivenANumberedPlaceholder() {
        assertThat(DeploymentLogSlugs.of(List.of("---", "***")).values()).containsExactlyInAnyOrder("x", "x-2");
    }

    @Test
    void of_whenANameIsBlank_thenItIsLeftOut() {
        assertThat(DeploymentLogSlugs.of(Arrays.asList("orders", " ", null))).containsOnlyKeys("orders");
    }
}
