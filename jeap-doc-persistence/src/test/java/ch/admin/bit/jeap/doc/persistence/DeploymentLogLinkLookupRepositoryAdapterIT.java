package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.BuildTrigger;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinkLookup;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogLinkLookupRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** The pages each published part of a deployment site has, against a real PostgreSQL. */
class DeploymentLogLinkLookupRepositoryAdapterIT extends PostgresTestContainerBase {

    private static final Instant FIRST = Instant.parse("2026-12-11T09:00:00Z");
    private static final Instant NEXT = Instant.parse("2026-12-11T10:00:00Z");

    /** A site of this class's own: the build records it needs are not another class's. */
    private static final String SITE = "linked-deployments";
    private static final PartKey SHELL = PartKey.shellOf(SITE);
    private static final PartKey SHIPPING = PartKey.of(SITE, "system-shipping");
    private static final PartKey SHIP = PartKey.of(SITE, "changes-ship");

    @Autowired
    private DeploymentLogLinkLookupRepository lookups;

    @Autowired
    private DocumentationBuildRepository builds;

    @Autowired
    private DataSource dataSource;

    /** Only this class writes the lookups, and each test starts without any. */
    @BeforeEach
    void noLookups() {
        new JdbcTemplate(dataSource).update("delete from deploymentlog_link_lookup");
    }

    @Test
    void of_beforeAnyPartIsStored_thenNone() {
        assertThat(lookups.newestSite()).isEmpty();
        assertThat(lookups.versionOf(SITE)).isEmpty();
        assertThat(lookups.of(SITE)).isEmpty();
    }

    /** Each part stores its own pages; the site's lookup is all of them, the newest part's time its time. */
    @Test
    void store_thenThePagesOfEveryPartAreReadBackAsOne() {
        lookups.store(SHELL, buildOf(SHELL), DeploymentLogLinkLookup.none(FIRST));
        lookups.store(SHIPPING, buildOf(SHIPPING), new DeploymentLogLinkLookup(FIRST,
                Map.of("shipping", "systems/shipping/"),
                Map.of("shipping", Map.of("shipping-api", "systems/shipping/components/shipping-api/",
                        "shipping-ui", "systems/shipping/components/shipping-ui/")), Map.of()));
        lookups.store(SHIP, buildOf(SHIP), issue(NEXT, "changes/ship/ship-7/"));

        assertThat(lookups.of(SITE)).contains(new DeploymentLogLinkLookup(NEXT,
                Map.of("shipping", "systems/shipping/"),
                Map.of("shipping", Map.of("shipping-api", "systems/shipping/components/shipping-api/",
                        "shipping-ui", "systems/shipping/components/shipping-ui/")),
                Map.of("ship-7", "changes/ship/ship-7/")));
    }

    /** The pages of the part's previous publication do not linger, and those of the other parts stay. */
    @Test
    void store_whenThePartHasALookup_thenOnlyItsOwnIsReplacedWhole() {
        lookups.store(SHIPPING, buildOf(SHIPPING), system(FIRST, "shipping", "systems/shipping/"));
        lookups.store(SHIP, buildOf(SHIP), issue(FIRST, "changes/ship/ship-7/"));

        lookups.store(SHIPPING, buildOf(SHIPPING), system(NEXT, "orders", "systems/orders/"));

        assertThat(lookups.of(SITE)).contains(new DeploymentLogLinkLookup(NEXT,
                Map.of("orders", "systems/orders/"), Map.of(), Map.of("ship-7", "changes/ship/ship-7/")));
    }

    @Test
    void store_whenALaterBuildOfThePartStoredOneAlready_thenThatOneStays() {
        long earlier = buildOf(SHIPPING);
        long later = buildOf(SHIPPING);
        DeploymentLogLinkLookup next = system(NEXT, "orders", "systems/orders/");
        lookups.store(SHIPPING, later, next);

        lookups.store(SHIPPING, earlier, system(FIRST, "shipping", "systems/shipping/"));

        assertThat(lookups.of(SITE)).contains(next);
    }

    /** A part that departs or is removed takes its pages along with the records of its builds. */
    @Test
    void forgetPart_thenThePartsPagesAreGone_andTheVersionMoves() {
        lookups.store(SHIPPING, buildOf(SHIPPING), system(FIRST, "shipping", "systems/shipping/"));
        lookups.store(SHIP, buildOf(SHIP), issue(FIRST, "changes/ship/ship-7/"));
        Optional<String> before = lookups.versionOf(SITE);

        builds.forgetPart(SHIP);

        assertThat(lookups.of(SITE)).contains(system(FIRST, "shipping", "systems/shipping/"));
        assertThat(lookups.versionOf(SITE)).isPresent().isNotEqualTo(before);
        assertThat(new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from deploymentlog_link_page where part = ?", Integer.class, SHIP.part()))
                .isZero();
    }

    /** The version moves with every part stored, so that a held lookup is read again; and only then. */
    @Test
    void versionOf_thenTheSameUntilAPartIsStored() {
        lookups.store(SHIPPING, buildOf(SHIPPING), system(FIRST, "shipping", "systems/shipping/"));
        Optional<String> first = lookups.versionOf(SITE);
        assertThat(lookups.versionOf(SITE)).isEqualTo(first);

        lookups.store(SHIP, buildOf(SHIP), issue(FIRST, "changes/ship/ship-7/"));
        Optional<String> second = lookups.versionOf(SITE);
        lookups.store(SHIPPING, buildOf(SHIPPING), system(FIRST, "shipping", "systems/shipping/"));

        assertThat(List.of(first, second, lookups.versionOf(SITE))).doesNotHaveDuplicates();
    }

    @Test
    void newestSite_andOf_withSeveralSites_thenThePartStoredLastAndEachSitesOwn() {
        PartKey other = PartKey.of("other-deployments", "system-orders");
        DeploymentLogLinkLookup first = system(FIRST, "shipping", "systems/shipping/");
        lookups.store(SHIPPING, buildOf(SHIPPING), first);
        lookups.store(other, buildOf(other), system(NEXT, "orders", "systems/orders/"));

        assertThat(lookups.newestSite()).contains("other-deployments");
        assertThat(lookups.of(SITE)).contains(first);
        assertThat(lookups.versionOf("unpublished")).isEmpty();
        assertThat(lookups.of("unpublished")).isEmpty();
    }

    /** A part's pages are written as one batch; a project with many issue views is no special case. */
    @Test
    void store_withThousandsOfPages_thenAllAreReadBack() {
        Map<String, String> issues = new HashMap<>();
        for (int number = 1; number <= 3000; number++) {
            issues.put("ship-" + number, "changes/ship/ship-" + number + "/");
        }
        lookups.store(SHIP, buildOf(SHIP), new DeploymentLogLinkLookup(FIRST, Map.of(), Map.of(), issues));

        assertThat(lookups.of(SITE)).get().extracting(DeploymentLogLinkLookup::issues).isEqualTo(issues);
    }

    /**
     * A lookup stored before the site was published in parts was one of the whole site, by its shell. It stays
     * the shell's, under the shell's published build, until the shell's next publication replaces it; one without
     * a published shell is dropped.
     */
    @Test
    void migration_thenALookupOfTheWholeSiteIsTheShells() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        String schema = "link_lookup_migration";
        jdbc.execute("drop schema if exists " + schema + " cascade");
        try {
            migrate(schema, "1.16.0");
            jdbc.update("insert into " + schema + ".documentation_build (id, site, part, trigger_kind, state, "
                        + "started_at, instance) values (41, 'deployments', 'shell', 'IMPORT', 'SUCCEEDED', now(), "
                        + "'test'), (42, 'deployments', 'shell', 'IMPORT', 'FAILED', now(), 'test')");
            jdbc.update("insert into " + schema + ".deploymentlog_link_lookup (site_id, generated_at) values "
                        + "('deployments', now()), ('never-published', now())");
            jdbc.update("insert into " + schema + ".deploymentlog_link_page "
                        + "(site_id, kind, name_key, component_key, path) values "
                        + "('deployments', 'SYSTEM', 'shipping', '', 'systems/shipping/'), "
                        + "('never-published', 'SYSTEM', 'shipping', '', 'systems/shipping/')");

            migrate(schema, "latest");

            assertThat(jdbc.queryForList("select site_id, part, build_id from " + schema
                                         + ".deploymentlog_link_lookup"))
                    .containsExactly(Map.of("site_id", "deployments", "part", "shell", "build_id", 41L));
            assertThat(jdbc.queryForList("select site_id, part, path from " + schema + ".deploymentlog_link_page"))
                    .containsExactly(Map.of("site_id", "deployments", "part", "shell", "path", "systems/shipping/"));
        } finally {
            jdbc.execute("drop schema if exists " + schema + " cascade");
        }
    }

    /** On connections of its own, so that the schema it works in is not left set on those of the pool. */
    private static void migrate(String schema, String target) {
        PostgreSQLContainer container = DocPostgresTestContainer.container();
        Flyway.configure().dataSource(container.getJdbcUrl(), container.getUsername(), container.getPassword())
                .schemas(schema).target(target).load().migrate();
    }

    /** A build of the part, recorded as the database requires before its lookup can be stored. */
    private long buildOf(PartKey part) {
        return builds.start(part, BuildTrigger.IMPORT, "test", FIRST, null).id();
    }

    private static DeploymentLogLinkLookup system(Instant generatedAt, String system, String path) {
        return new DeploymentLogLinkLookup(generatedAt, Map.of(system, path), Map.of(), Map.of());
    }

    private static DeploymentLogLinkLookup issue(Instant generatedAt, String path) {
        return new DeploymentLogLinkLookup(generatedAt, Map.of(), Map.of(), Map.of("ship-7", path));
    }
}
