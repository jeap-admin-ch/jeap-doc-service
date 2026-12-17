package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DeploymentLogPresentationProperties;
import ch.admin.bit.jeap.doc.domain.DeploymentLogExcerptProperties;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.NoArchitectureModel;
import ch.admin.bit.jeap.doc.domain.NoCustomDocumentation;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.content.DeploymentLogContent;
import ch.admin.bit.jeap.doc.domain.content.StaticSiteContent;
import ch.admin.bit.jeap.doc.domain.content.SystemDocumentationContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The deployment excerpt of an architecture page's components: answered from what the import stored, only where
 * a site shows the deployment log, and linking to the pages that site's newest publication has.
 */
class DeploymentExcerptsTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T12:00:00Z"), ZoneId.of("Europe/Zurich"));

    private final StoredDeploymentLog stored = new StoredDeploymentLog();
    private final InMemoryLinkLookups lookups = new InMemoryLinkLookups();

    @Test
    void ofComponents_thenTheCurrentVersionPerEnvironmentAndTheLatestDeployments() {
        storeOrders();
        publishTheSite();

        DeploymentExcerpt excerpt = excerpts(Map.of("deployments", deploymentSite())).ofComponents(
                List.of("orders-api")).orElseThrow();

        assertThat(excerpt.components()).singleElement().isEqualTo(new DeploymentExcerpt.Component("orders-api",
                new DeploymentExcerpt.SystemLink("orders", "/site/deployments/systems/orders/"),
                "/site/deployments/systems/orders/components/orders-api/",
                List.of(new DeploymentExcerpt.Current("REF", "1.3.0-20261118090000",
                                at("2026-11-19T09:00:00+01:00"), "SUCCESS", details("orders-api-REF-3")),
                        new DeploymentExcerpt.Current("PROD", "1.2.0", at("2026-11-10T15:00:00+01:00"), "SUCCESS",
                                details("orders-api-PROD-1"))),
                List.of(new DeploymentExcerpt.Deployment("PROD", "1.3.0-20261118090000",
                                at("2026-11-20T08:00:00+01:00"), "STARTED", false, details("orders-api-PROD-5")),
                        new DeploymentExcerpt.Deployment("REF", "1.3.0-20261118090000",
                                at("2026-11-19T09:00:00+01:00"), "SUCCESS", false, details("orders-api-REF-3")),
                        new DeploymentExcerpt.Deployment("REF", "1.2.1", at("2026-11-18T09:00:00+01:00"),
                                "FAILURE", false, details("orders-api-REF-2")),
                        new DeploymentExcerpt.Deployment("DEV", "1.2.1", at("2026-11-17T09:00:00+01:00"),
                                "CANCELLED", false, details("orders-api-DEV-4")),
                        new DeploymentExcerpt.Deployment("DEV", "1.0.0", at("2026-11-16T09:00:00+01:00"),
                                "SUCCESS", true, details("orders-api-DEV-0")))));
    }

    @Test
    void ofComponents_thenAtMostFiveDeploymentsOfEachComponent() {
        storeOrders();
        stored.deployments(entry("orders-api-DEV-old", false, "SUCCESS", "2026-11-01T08:00:00Z", "orders",
                "orders-api", "DEV", "0.9.0"));

        DeploymentExcerpt excerpt = excerpts(Map.of("deployments", deploymentSite()))
                .ofComponents(List.of("orders-api")).orElseThrow();

        assertThat(excerpt.components().getFirst().lastDeployments()).hasSize(DeploymentExcerpts.LAST_DEPLOYMENTS)
                .noneMatch(deployment -> "0.9.0".equals(deployment.version()));
    }

    /** The data files the component under a system named otherwise than the architecture model's. */
    @Test
    void ofComponents_whenTheDeploymentDataNamesTheSystemOtherwise_thenItsSystem() {
        stored.systems(new DeploymentLogSystems(List.of(system("ops-orders", "orders-batch"))))
                .currentState(new DeploymentLogCurrentState("ops-orders", List.of(new DeploymentLogCurrentState.Component(
                        "orders-batch", true, List.of(cell("PROD", "2.0.0", "2026-11-12T10:00:00Z", "batch-1"))))))
                .deployments(entry("batch-1", false, "SUCCESS", "2026-11-12T10:00:00Z", "ops-orders",
                        "orders-batch", "PROD", "2.0.0"));
        publishTheSite();

        DeploymentExcerpt.Component component = excerpts(Map.of("deployments", deploymentSite()))
                .ofComponents(List.of("orders-batch")).orElseThrow().components().getFirst();

        assertThat(component.system()).isEqualTo(new DeploymentExcerpt.SystemLink("ops-orders",
                "/site/deployments/systems/ops-orders/"));
    }

    @Test
    void ofComponents_thenAComponentIsFoundIgnoringCase_andTheUnknownOnesAreLeftOut() {
        storeOrders();

        DeploymentExcerpt excerpt = excerpts(Map.of("deployments", deploymentSite()))
                .ofComponents(List.of("Orders-API", "orders-unknown")).orElseThrow();

        assertThat(excerpt.components()).extracting(DeploymentExcerpt.Component::name).containsExactly("orders-api");
    }

    @Test
    void ofComponents_whenTheDataKnowsNoneOfTheComponents_thenNothing() {
        storeOrders();

        assertThat(excerpts(Map.of("deployments", deploymentSite())).ofComponents(List.of("shipping-api")))
                .isEmpty();
    }

    /** A component the index lists, but that never ran anywhere, has nothing to show. */
    @Test
    void ofComponents_whenTheComponentWasNeverDeployed_thenNothing() {
        stored.systems(new DeploymentLogSystems(List.of(system("orders", "orders-web"))));

        assertThat(excerpts(Map.of("deployments", deploymentSite())).ofComponents(List.of("orders-web"))).isEmpty();
    }

    /** Several components are sorted by name, as the page lists them. */
    @Test
    void ofComponents_thenTheComponentsSortedByName() {
        storeOrders();
        stored.systems(new DeploymentLogSystems(List.of(system("orders", "orders-web", "orders-api"))))
                .deployments(entry("orders-web-DEV-1", false, "SUCCESS", "2026-11-15T08:00:00Z", "orders",
                        "orders-web", "DEV", "3.0.0"));

        DeploymentExcerpt excerpt = excerpts(Map.of("deployments", deploymentSite()))
                .ofComponents(List.of("orders-web", "orders-api")).orElseThrow();

        assertThat(excerpt.components()).extracting(DeploymentExcerpt.Component::name)
                .containsExactly("orders-api", "orders-web");
        assertThat(excerpt.components().get(1).current()).isEmpty();
    }

    /** Before the site is first published, it has no page to link to - not even the details page. */
    @Test
    void ofComponents_whenTheSiteWasNotPublishedYet_thenWithoutLinks() {
        storeOrders();

        DeploymentExcerpt.Component component = excerpts(Map.of("deployments", deploymentSite()))
                .ofComponents(List.of("orders-api")).orElseThrow().components().getFirst();

        assertThat(component.link()).isNull();
        assertThat(component.system().link()).isNull();
        assertThat(component.current()).allSatisfy(current -> assertThat(current.details()).isNull());
        assertThat(component.lastDeployments()).allSatisfy(deployment -> assertThat(deployment.details()).isNull());
    }

    @Test
    void ofComponents_whenTheLinksCannotBeRead_thenWithoutLinks() {
        storeOrders();
        publishTheSite();
        lookups.failWith(new IllegalStateException("database timeout"));

        DeploymentExcerpt.Component component = excerpts(Map.of("deployments", deploymentSite()))
                .ofComponents(List.of("orders-api")).orElseThrow().components().getFirst();

        assertThat(component.link()).isNull();
        assertThat(component.current()).isNotEmpty();
    }

    /** A component without a page on the site - none within its time window - is not linked. */
    @Test
    void ofComponents_whenTheComponentHasNoPage_thenOnlyItsSystemIsLinked() {
        storeOrders();
        lookups.store(PartKey.of("deployments", "system-orders"),
                new DeploymentLogLinkLookup(Instant.parse("2026-11-20T11:00:00Z"),
                Map.of("orders", "/systems/orders/"), Map.of(), Map.of()));

        DeploymentExcerpt.Component component = excerpts(Map.of("deployments", deploymentSite()))
                .ofComponents(List.of("orders-api")).orElseThrow().components().getFirst();

        assertThat(component.link()).isNull();
        assertThat(component.system().link()).isEqualTo("/site/deployments/systems/orders/");
    }

    /** Another site's pages are not this site's: its newer publication does not link this one. */
    @Test
    void ofComponents_whenOnlyAnotherSiteWasPublished_thenWithoutLinks() {
        storeOrders();
        publishTheSite("deployments");
        DeploymentLogExcerptProperties properties = new DeploymentLogExcerptProperties();
        properties.setSite("history");

        DeploymentExcerpt.Component component = excerpts(sites("deployments", "history"), properties)
                .ofComponents(List.of("orders-api")).orElseThrow().components().getFirst();

        assertThat(component.link()).isNull();
        assertThat(component.system().link()).isNull();
        assertThat(component.current()).allSatisfy(current -> assertThat(current.details()).isNull());
    }

    /** A current version whose deployment is not stored here is shown, without details that would not open. */
    @Test
    void ofComponents_whenTheDeploymentOfACurrentVersionIsNotStored_thenItHasNoDetails() {
        storeOrders();
        stored.currentState(new DeploymentLogCurrentState("orders", List.of(new DeploymentLogCurrentState.Component(
                "orders-api", true, List.of(cell("PROD", "1.1.0", "2026-10-01T14:00:00Z", "orders-api-PROD-gone"))))));
        publishTheSite();

        DeploymentExcerpt.Component component = excerpts(Map.of("deployments", deploymentSite()))
                .ofComponents(List.of("orders-api")).orElseThrow().components().getFirst();

        assertThat(component.current()).containsExactly(new DeploymentExcerpt.Current("PROD", "1.1.0",
                at("2026-10-01T16:00:00+02:00"), null, null));
    }

    /** Two systems may each have a component of one name; the excerpt shows the one it matched. */
    @Test
    void ofComponents_whenAnotherSystemHasAComponentOfTheSameName_thenOnlyItsOwnDeployments() {
        storeOrders();
        stored.systems(new DeploymentLogSystems(List.of(system("orders", "orders-api"), system("legacy", "orders-api"))))
                .deployments(entry("legacy-orders-api-1", false, "SUCCESS", "2026-11-20T09:00:00Z", "legacy",
                        "orders-api", "PROD", "0.1.0"));

        DeploymentExcerpt.Component component = excerpts(Map.of("deployments", deploymentSite()))
                .ofComponents(List.of("orders-api")).orElseThrow().components().getFirst();

        assertThat(component.system().name()).isEqualTo("orders");
        assertThat(component.lastDeployments()).hasSize(DeploymentExcerpts.LAST_DEPLOYMENTS)
                .noneMatch(deployment -> "0.1.0".equals(deployment.version()));
    }

    /** What is stored is not shown on any open site then, so it is not answered either. */
    @Test
    void ofComponents_whenNoSiteShowsTheDeploymentLog_thenNothing() {
        storeOrders();

        assertThat(excerpts(Map.of("static", staticSite())).ofComponents(List.of("orders-api"))).isEmpty();
    }

    @Test
    void ofComponents_withoutAName_thenNothing() {
        storeOrders();
        DeploymentExcerpts excerpts = excerpts(Map.of("deployments", deploymentSite()));

        assertThat(excerpts.ofComponents(List.of())).isEmpty();
        assertThat(excerpts.ofComponents(List.of(" "))).isEmpty();
        assertThat(excerpts.ofComponents(null)).isEmpty();
    }

    @Test
    void ofComponents_withTooManyNames_thenRefused() {
        DeploymentExcerpts excerpts = excerpts(Map.of("deployments", deploymentSite()));
        List<String> names = IntStream.rangeClosed(0, DeploymentExcerpts.MAX_COMPONENTS)
                .mapToObj(index -> "component-" + index).toList();

        assertThatThrownBy(() -> excerpts.ofComponents(names)).isInstanceOf(IllegalArgumentException.class);
    }

    /** A site served at a route of its own prefixes every link with it; the default site has none. */
    @Test
    void ofComponents_whenTheSiteIsTheDefaultOne_thenTheLinksHaveNoPrefix() {
        storeOrders();
        publishTheSite("default");

        DeploymentExcerpt.Component component = excerpts(Map.of("default", deploymentSite()))
                .ofComponents(List.of("orders-api")).orElseThrow().components().getFirst();

        assertThat(component.link()).isEqualTo("/systems/orders/components/orders-api/");
    }

    @Test
    void construction_whenSeveralSitesShowTheDeploymentLog_thenTheNamedOne() {
        storeOrders();
        publishTheSite("history");
        DeploymentLogExcerptProperties properties = new DeploymentLogExcerptProperties();
        properties.setSite("history");

        DeploymentExcerpt.Component component = excerpts(sites("deployments", "history"), properties)
                .ofComponents(List.of("orders-api")).orElseThrow().components().getFirst();

        assertThat(component.link()).isEqualTo("/site/history/systems/orders/components/orders-api/");
    }

    @Test
    void construction_whenSeveralSitesShowTheDeploymentLogAndNoneIsNamed_thenRefused() {
        assertThatThrownBy(() -> excerpts(sites("deployments", "history"), new DeploymentLogExcerptProperties()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("jeap.doc.deploymentlog.excerpts.site");
    }

    @Test
    void construction_whenTheNamedSiteDoesNotShowTheDeploymentLog_thenRefused() {
        DeploymentLogExcerptProperties properties = new DeploymentLogExcerptProperties();
        properties.setSite("static");

        assertThatThrownBy(() -> excerpts(Map.of("deployments", deploymentSite(), "static", staticSite()),
                properties)).isInstanceOf(IllegalStateException.class).hasMessageContaining("'static'");
    }

    /**
     * The system orders with the component orders-api: on REF and PROD now, with five deployments in every state
     * and an undeployment on DEV; one more of another component.
     */
    private void storeOrders() {
        stored.systems(new DeploymentLogSystems(List.of(system("orders", "orders-api"), system("shipping"))))
                .currentState(new DeploymentLogCurrentState("orders", List.of(new DeploymentLogCurrentState.Component(
                        "orders-api", true, List.of(
                        cell("REF", "1.3.0-20261118090000", "2026-11-19T08:00:00Z", "orders-api-REF-3"),
                        cell("PROD", "1.2.0", "2026-11-10T14:00:00Z", "orders-api-PROD-1"))))))
                .deployments(
                        entry("orders-api-PROD-1", false, "SUCCESS", "2026-11-10T14:00:00Z", "orders", "orders-api",
                                "PROD", "1.2.0"),
                        entry("orders-api-DEV-0", true, "SUCCESS", "2026-11-16T08:00:00Z", "orders", "orders-api",
                                "DEV", "1.0.0"),
                        entry("orders-api-DEV-4", false, "CANCELLED", "2026-11-17T08:00:00Z", "orders",
                                "orders-api", "DEV", "1.2.1"),
                        entry("orders-api-REF-2", false, "FAILURE", "2026-11-18T08:00:00Z", "orders", "orders-api",
                                "REF", "1.2.1"),
                        entry("orders-api-REF-3", false, "SUCCESS", "2026-11-19T08:00:00Z", "orders", "orders-api",
                                "REF", "1.3.0-20261118090000"),
                        entry("orders-api-PROD-5", false, "STARTED", "2026-11-20T07:00:00Z", "orders",
                                "orders-api", "PROD", "1.3.0-20261118090000"),
                        entry("shipping-api-PROD-1", false, "SUCCESS", "2026-11-20T07:30:00Z", "shipping",
                                "shipping-api", "PROD", "4.0.0"));
    }

    private void publishTheSite() {
        publishTheSite("deployments");
    }

    private void publishTheSite(String siteId) {
        lookups.store(PartKey.of(siteId, "system-orders"),
                new DeploymentLogLinkLookup(Instant.parse("2026-11-20T11:00:00Z"),
                Map.of("orders", "/systems/orders/", "ops-orders", "/systems/ops-orders/"),
                Map.of("orders", Map.of("orders-api", "/systems/orders/components/orders-api/")), Map.of()));
    }

    private DeploymentExcerpts excerpts(Map<String, SiteProperties.Site> sites) {
        return excerpts(sites, new DeploymentLogExcerptProperties());
    }

    private DeploymentExcerpts excerpts(Map<String, SiteProperties.Site> sites,
                                        DeploymentLogExcerptProperties properties) {
        SiteProperties siteProperties = new SiteProperties();
        siteProperties.setSites(new LinkedHashMap<>(sites));
        DocumentationSites configured = new DocumentationSites(siteProperties);
        DeploymentLogUpstream upstream = mock(DeploymentLogUpstream.class);
        when(upstream.isConfigured()).thenReturn(true);
        ContentSources sources = new ContentSources(List.of(
                new SystemDocumentationContent(new NoArchitectureModel(), new NoCustomDocumentation()),
                new StaticSiteContent(), new DeploymentLogContent(upstream, stored, stored,
                new DeploymentLogActiveProjects(stored, stored, new DeploymentLogPresentationProperties(), CLOCK))),
                configured);
        return new DeploymentExcerpts(stored, stored.deployments, stored, new DeploymentLogLinkLookups(lookups),
                configured, sources, properties, CLOCK);
    }

    private static Map<String, SiteProperties.Site> sites(String... deploymentSites) {
        Map<String, SiteProperties.Site> sites = new LinkedHashMap<>();
        for (String id : deploymentSites) {
            sites.put(id, deploymentSite());
        }
        return sites;
    }

    private static SiteProperties.Site deploymentSite() {
        return site(DeploymentLogContent.SOURCE_ID);
    }

    private static SiteProperties.Site staticSite() {
        return site(StaticSiteContent.SOURCE_ID);
    }

    private static SiteProperties.Site site(String content) {
        SiteProperties.Site site = new SiteProperties.Site();
        site.setTitle("Site");
        site.setPerEnvironment(false);
        site.setContent(content);
        return site;
    }

    private static DeploymentLogSystems.SystemEntry system(String name, String... components) {
        return new DeploymentLogSystems.SystemEntry(name, null, List.of(), Arrays.stream(components)
                .map(component -> new DeploymentLogSystems.ComponentEntry(component, true)).toList());
    }

    private static DeploymentLogCurrentState.Cell cell(String environment, String version, String deployedAt,
                                                       String externalId) {
        return new DeploymentLogCurrentState.Cell(environment, version, Instant.parse(deployedAt), externalId,
                DeploymentLogDrift.CONSISTENT);
    }

    private static DeploymentLogEntry entry(String externalId, boolean undeployment, String state, String startedAt,
                                            String system, String component, String environment, String version) {
        return new DeploymentLogEntry(externalId, undeployment, state, Instant.parse(startedAt), null, null, system,
                component, environment, List.of(), version, List.of());
    }

    private static OffsetDateTime at(String time) {
        return OffsetDateTime.parse(time);
    }

    private static String details(String externalId) {
        return "/site/deployments/deployment/?id=" + externalId;
    }
}
