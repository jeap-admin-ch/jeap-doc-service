package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinkLookup;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogLinkLookupRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The pages each published deployment site has, against a real PostgreSQL. */
class DeploymentLogLinkLookupRepositoryAdapterIT extends PostgresTestContainerBase {

    private static final Instant FIRST = Instant.parse("2026-12-11T09:00:00Z");
    private static final Instant NEXT = Instant.parse("2026-12-11T10:00:00Z");

    @Autowired
    private DeploymentLogLinkLookupRepository lookups;

    @Autowired
    private DataSource dataSource;

    /** Only this class writes the lookups, and each test starts without any. */
    @BeforeEach
    void noLookups() {
        new JdbcTemplate(dataSource).update("delete from deploymentlog_link_lookup");
    }

    @Test
    void newest_beforeAnyIsStored_thenNone() {
        assertThat(lookups.newestGeneratedAt()).isEmpty();
        assertThat(lookups.newest()).isEmpty();
    }

    @Test
    void store_thenEveryPageIsReadBack() {
        DeploymentLogLinkLookup lookup = new DeploymentLogLinkLookup(FIRST,
                Map.of("shipping", "systems/shipping/", "orders", "systems/orders/"),
                Map.of("shipping", Map.of("shipping-api", "systems/shipping/components/shipping-api/",
                        "shipping-ui", "systems/shipping/components/shipping-ui/")),
                Map.of("ship-7", "changes/ship/ship-7/"));

        lookups.store("deployments", lookup);

        assertThat(lookups.newestGeneratedAt()).contains(FIRST);
        assertThat(lookups.newest()).contains(lookup);
    }

    /** The pages of the previous publication do not linger: a lookup is replaced whole. */
    @Test
    void store_whenTheSiteHasALookup_thenItIsReplacedWhole() {
        lookups.store("deployments", new DeploymentLogLinkLookup(FIRST, Map.of("shipping", "systems/shipping/"),
                Map.of(), Map.of("ship-7", "changes/ship/ship-7/")));
        DeploymentLogLinkLookup next = new DeploymentLogLinkLookup(NEXT, Map.of("orders", "systems/orders/"),
                Map.of(), Map.of());

        lookups.store("deployments", next);

        assertThat(lookups.newest()).contains(next);
    }

    @Test
    void store_whenALaterBuildStoredOneAlready_thenThatOneStays() {
        DeploymentLogLinkLookup next = new DeploymentLogLinkLookup(NEXT, Map.of("orders", "systems/orders/"),
                Map.of(), Map.of());
        lookups.store("deployments", next);

        lookups.store("deployments", new DeploymentLogLinkLookup(FIRST, Map.of("shipping", "systems/shipping/"),
                Map.of(), Map.of()));

        assertThat(lookups.newest()).contains(next);
    }

    @Test
    void newest_withSeveralSites_thenTheOneWrittenLast() {
        lookups.store("deployments", new DeploymentLogLinkLookup(FIRST, Map.of("shipping", "systems/shipping/"),
                Map.of(), Map.of()));
        DeploymentLogLinkLookup next = new DeploymentLogLinkLookup(NEXT, Map.of(), Map.of(), Map.of());
        lookups.store("other-deployments", next);

        assertThat(lookups.newestGeneratedAt()).contains(NEXT);
        assertThat(lookups.newest()).contains(next);
    }

    @Test
    void of_withSeveralSites_thenThatSitesOwn() {
        DeploymentLogLinkLookup first = new DeploymentLogLinkLookup(FIRST, Map.of("shipping", "systems/shipping/"),
                Map.of("shipping", Map.of("shipping-api", "systems/shipping/components/shipping-api/")), Map.of());
        lookups.store("deployments", first);
        lookups.store("other-deployments", new DeploymentLogLinkLookup(NEXT, Map.of("orders", "systems/orders/"),
                Map.of(), Map.of()));

        assertThat(lookups.generatedAtOf("deployments")).contains(FIRST);
        assertThat(lookups.of("deployments")).contains(first);
        assertThat(lookups.generatedAtOf("unpublished")).isEmpty();
        assertThat(lookups.of("unpublished")).isEmpty();
    }

    /** A whole site's pages are written as one batch; a site with many issue views is no special case. */
    @Test
    void store_withThousandsOfPages_thenAllAreReadBack() {
        Map<String, String> issues = new HashMap<>();
        for (int number = 1; number <= 3000; number++) {
            issues.put("ship-" + number, "changes/ship/ship-" + number + "/");
        }
        lookups.store("deployments", new DeploymentLogLinkLookup(FIRST, Map.of(), Map.of(), issues));

        assertThat(lookups.newest()).get().extracting(DeploymentLogLinkLookup::issues).isEqualTo(issues);
    }
}
