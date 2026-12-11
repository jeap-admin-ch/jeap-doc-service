package ch.admin.bit.jeap.doc.domain.deploymentlog;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The lookup the details link by is the one the newest publication stored, read again only when a newer one is
 * stored - by this instance or another.
 */
class DeploymentLogLinkLookupsTest {

    private static final Instant FIRST = Instant.parse("2026-12-11T09:00:00Z");
    private static final Instant NEXT = Instant.parse("2026-12-11T10:00:00Z");

    private final InMemoryLinkLookups stored = new InMemoryLinkLookups();
    private final DeploymentLogLinkLookups lookups = new DeploymentLogLinkLookups(stored);

    @Test
    void current_beforeTheFirstPublication_thenNone() {
        assertThat(lookups.current()).isEmpty();
    }

    @Test
    void current_whileNoNewerOneIsPublished_thenTheHeldOneWithoutReadingItAgain() {
        DeploymentLogLinkLookup first = lookupAt(FIRST, "systems/shipping/");
        lookups.published("deployments", first);

        assertThat(lookups.current()).containsSame(first);
        assertThat(lookups.current()).containsSame(first);
        assertThat(stored.reads()).isEqualTo(1);
    }

    /** Another instance may have published it: what decides is what is stored, not what this instance stored. */
    @Test
    void current_whenANewerOneIsStored_thenThatOne() {
        lookups.published("deployments", lookupAt(FIRST, "systems/shipping/"));
        lookups.current();
        DeploymentLogLinkLookup next = lookupAt(NEXT, "systems/shipping-2/");
        stored.store("deployments", next);

        assertThat(lookups.current()).containsSame(next);
    }

    /** Builds of one site may finish out of order; the site keeps the lookup of the later one. */
    @Test
    void published_whenAnOlderBuildFinishesLast_thenTheNewerLookupStays() {
        DeploymentLogLinkLookup next = lookupAt(NEXT, "systems/shipping-2/");
        lookups.published("deployments", next);
        lookups.published("deployments", lookupAt(FIRST, "systems/shipping/"));

        assertThat(lookups.current()).containsSame(next);
    }

    /** Each site has pages of its own: another site's newer publication is not this site's. */
    @Test
    void ofSite_thenThatSitesNewestOnly_heldUntilANewerOneOfItIsStored() {
        DeploymentLogLinkLookup history = lookupAt(FIRST, "systems/shipping/");
        lookups.published("history", history);
        lookups.published("deployments", lookupAt(NEXT, "systems/shipping-2/"));

        assertThat(lookups.ofSite("history")).containsSame(history);
        assertThat(lookups.ofSite("history")).containsSame(history);
        assertThat(stored.reads()).isEqualTo(1);
        assertThat(lookups.ofSite("archive")).isEmpty();

        DeploymentLogLinkLookup next = lookupAt(NEXT, "systems/shipping-3/");
        stored.store("history", next);
        assertThat(lookups.ofSite("history")).containsSame(next);
    }

    @Test
    void linksOf_thenFoundIgnoringCaseAndUnderTheKeysTheChangelogNames() {
        DeploymentLogLinkLookup lookup = new DeploymentLogLinkLookup(FIRST, Map.of("shipping", "systems/shipping/"),
                Map.of("shipping", Map.of("shipping-api", "systems/shipping/components/shipping-api/")),
                Map.of("ship-7", "changes/ship/ship-7/"));

        assertThat(lookup.linksOf("SHIPPING", "Shipping-API", Arrays.asList("Ship-7", null, "SHIP-8", "SHIP-7")))
                .isEqualTo(new DeploymentLogLinks("systems/shipping/", "systems/shipping/components/shipping-api/",
                        Map.of("Ship-7", "changes/ship/ship-7/", "SHIP-7", "changes/ship/ship-7/")));
        assertThat(lookup.linksOf("shipping", "shipping-worker", List.of()))
                .isEqualTo(new DeploymentLogLinks("systems/shipping/", null, Map.of()));
        assertThat(lookup.linksOf(null, null, List.of())).isEqualTo(DeploymentLogLinks.NONE);
    }

    private static DeploymentLogLinkLookup lookupAt(Instant generatedAt, String systemPath) {
        return new DeploymentLogLinkLookup(generatedAt, Map.of("shipping", systemPath), Map.of(), Map.of());
    }
}
