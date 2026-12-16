package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.PartKey;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The lookup the details link by is that of the newest publication of each part of the site, read again only when
 * a part is stored or removed - by this instance or another.
 */
class DeploymentLogLinkLookupsTest {

    private static final Instant FIRST = Instant.parse("2026-12-11T09:00:00Z");
    private static final Instant NEXT = Instant.parse("2026-12-11T10:00:00Z");

    private static final PartKey SHELL = PartKey.shellOf("deployments");
    private static final PartKey SHIPPING = PartKey.of("deployments", "system-shipping");
    private static final PartKey SHIP = PartKey.of("deployments", "changes-ship");

    private final InMemoryLinkLookups stored = new InMemoryLinkLookups();
    private final DeploymentLogLinkLookups lookups = new DeploymentLogLinkLookups(stored);

    @Test
    void current_beforeTheFirstPublication_thenNone() {
        assertThat(lookups.current()).isEmpty();
    }

    /** Each part contributes the pages it publishes; the details link to all of them. */
    @Test
    void current_thenThePagesOfEveryPartTogether() {
        lookups.published(SHELL, 1, DeploymentLogLinkLookup.none(FIRST));
        lookups.published(SHIPPING, 2, systemAt(FIRST, "systems/shipping/"));
        lookups.published(SHIP, 3, issueAt(NEXT, "changes/ship/ship-7/"));

        assertThat(lookups.current()).contains(new DeploymentLogLinkLookup(NEXT,
                Map.of("shipping", "systems/shipping/"), Map.of(), Map.of("ship-7", "changes/ship/ship-7/")));
    }

    @Test
    void current_whileNoPartIsStored_thenTheHeldOneWithoutReadingItAgain() {
        lookups.published(SHIPPING, 1, systemAt(FIRST, "systems/shipping/"));

        DeploymentLogLinkLookup first = lookups.current().orElseThrow();
        assertThat(lookups.current()).containsSame(first);
        assertThat(stored.reads()).isEqualTo(1);
    }

    /** Another instance may have published it: what decides is what is stored, not what this instance stored. */
    @Test
    void current_whenAPartIsStoredAgain_thenItsNewPages() {
        lookups.published(SHIPPING, 1, systemAt(FIRST, "systems/shipping/"));
        lookups.current();
        stored.store(SHIPPING, 2, systemAt(NEXT, "systems/shipping-2/"));

        assertThat(lookups.current()).get().extracting(DeploymentLogLinkLookup::systems)
                .isEqualTo(Map.of("shipping", "systems/shipping-2/"));
    }

    /** A part that departed or was removed takes its pages with it. */
    @Test
    void current_whenAPartIsRemoved_thenItsPagesAreGone() {
        lookups.published(SHIPPING, 1, systemAt(FIRST, "systems/shipping/"));
        lookups.published(SHIP, 2, issueAt(FIRST, "changes/ship/ship-7/"));
        lookups.current();

        stored.forget(SHIP);

        assertThat(lookups.current()).get().extracting(DeploymentLogLinkLookup::issues).isEqualTo(Map.of());
    }

    /** Builds of one part may finish out of order; the part keeps the lookup of the later one. */
    @Test
    void published_whenAnOlderBuildOfThePartFinishesLast_thenTheNewerLookupStays() {
        lookups.published(SHIPPING, 2, systemAt(NEXT, "systems/shipping-2/"));
        lookups.published(SHIPPING, 1, systemAt(FIRST, "systems/shipping/"));

        assertThat(lookups.current()).get().extracting(DeploymentLogLinkLookup::systems)
                .isEqualTo(Map.of("shipping", "systems/shipping-2/"));
    }

    /** What the shell holds from a build of the whole site gives way to the part that now publishes the page. */
    @Test
    void current_whenTheShellStillHoldsThePagesOfTheWholeSite_thenThePartsPagesGoFirst() {
        lookups.published(SHELL, 1, new DeploymentLogLinkLookup(FIRST, Map.of("shipping", "systems/old-shipping/",
                "orders", "systems/orders/"), Map.of(), Map.of()));
        lookups.published(SHIPPING, 2, systemAt(NEXT, "systems/shipping/"));

        assertThat(lookups.current()).get().extracting(DeploymentLogLinkLookup::systems)
                .isEqualTo(Map.of("shipping", "systems/shipping/", "orders", "systems/orders/"));
    }

    /** Each site has pages of its own: another site's newer publication is not this site's. */
    @Test
    void ofSite_thenThatSitesPartsOnly_heldUntilAPartOfItIsStored() {
        PartKey history = PartKey.of("history", "system-shipping");
        lookups.published(history, 1, systemAt(FIRST, "systems/shipping/"));
        lookups.published(SHIPPING, 2, systemAt(NEXT, "systems/shipping-2/"));

        DeploymentLogLinkLookup held = lookups.ofSite("history").orElseThrow();
        assertThat(held.systems()).isEqualTo(Map.of("shipping", "systems/shipping/"));
        assertThat(lookups.ofSite("history")).containsSame(held);
        assertThat(stored.reads()).isEqualTo(1);
        assertThat(lookups.ofSite("archive")).isEmpty();

        stored.store(history, 3, systemAt(NEXT, "systems/shipping-3/"));
        assertThat(lookups.ofSite("history")).get().extracting(DeploymentLogLinkLookup::systems)
                .isEqualTo(Map.of("shipping", "systems/shipping-3/"));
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

    private static DeploymentLogLinkLookup systemAt(Instant generatedAt, String systemPath) {
        return new DeploymentLogLinkLookup(generatedAt, Map.of("shipping", systemPath), Map.of(), Map.of());
    }

    private static DeploymentLogLinkLookup issueAt(Instant generatedAt, String issuePath) {
        return new DeploymentLogLinkLookup(generatedAt, Map.of(), Map.of(), Map.of("ship-7", issuePath));
    }
}
