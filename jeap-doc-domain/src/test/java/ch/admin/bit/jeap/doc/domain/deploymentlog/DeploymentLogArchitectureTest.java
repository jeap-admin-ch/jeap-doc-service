package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.content.StaticSiteContent;
import ch.admin.bit.jeap.doc.domain.content.SystemDocumentationContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogArchitecture.EnvironmentModel;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogArchitecture.Models;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogArchitecture.SystemOwner;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModelFixture.component;
import static ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModelFixture.model;
import static ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModelFixture.system;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Where the deployment site links into the architecture documentation: by component name, never by the system's.
 */
class DeploymentLogArchitectureTest {

    private static final SiteEnvironment MAIN = new SiteEnvironment("prod", "PROD", "Production", 2, true, true);
    private static final SiteEnvironment DEV = new SiteEnvironment("dev", "DEV", "Development", 1, false, false);

    /**
     * The deployment log may name a system differently from the architecture repository - an old name, or one
     * with a prefix. The component's name is what leads to the right one.
     */
    @Test
    void ownerOf_whenTheSystemsAreNamedDifferently_thenTheComponentLeadsToTheArchitectureSystem() {
        Models models = models(new EnvironmentModel(MAIN, model(
                system("Orders", List.of(component("orders-api")), List.of(), List.of()))));

        assertThat(models.ownerOf("ORDERS-API")).get()
                .satisfies(owner -> {
                    assertThat(owner.system().name()).isEqualTo("Orders");
                    assertThat(owner.component().name()).isEqualTo("orders-api");
                    assertThat(owner.environment()).isEqualTo(MAIN);
                });
        assertThat(models.ownersOf(List.of("orders-api"))).extracting(owner -> owner.system().name())
                .containsExactly("Orders");
    }

    /** A link could lead to the wrong one of the two, so there is none. */
    @Test
    void ownerOf_whenTwoSystemsHoldTheComponentName_thenItHasNoOwner() {
        Models models = models(new EnvironmentModel(MAIN, model(
                system("Orders", List.of(component("gateway")), List.of(), List.of()),
                system("Shipping", List.of(component("gateway")), List.of(), List.of()))));

        assertThat(models.ownerOf("gateway")).isEmpty();
        assertThat(models.ownersOf(List.of("gateway"))).isEmpty();
    }

    /** The main environment first; a component only another environment knows is found there. */
    @Test
    void ownerOf_whenOnlyAnotherEnvironmentKnowsTheComponent_thenItIsFoundThere() {
        Models models = models(
                new EnvironmentModel(MAIN, model(system("Orders", List.of(component("orders-api")), List.of(),
                        List.of()))),
                new EnvironmentModel(DEV, model(system("Orders", List.of(component("orders-api"),
                        component("orders-preview")), List.of(), List.of()))));

        assertThat(models.ownerOf("orders-preview")).get().extracting(owner -> owner.environment())
                .isEqualTo(DEV);
        assertThat(models.ownerOf("orders-api")).get().extracting(owner -> owner.environment())
                .isEqualTo(MAIN);
        // The system itself is linked where the main environment documents it.
        assertThat(models.ownersOf(List.of("orders-preview"))).extracting(SystemOwner::environment)
                .containsExactly(MAIN);
    }

    /** One system of the deployment log spread over two of the architecture: both linked, the bigger first. */
    @Test
    void ownersOf_whenTheComponentsBelongToTwoSystems_thenBothTheOneOwningMostFirst() {
        Models models = models(new EnvironmentModel(MAIN, model(
                system("Billing", List.of(component("billing-api")), List.of(), List.of()),
                system("Orders", List.of(component("orders-api"), component("orders-ui")), List.of(), List.of()))));

        assertThat(models.ownersOf(List.of("billing-api", "orders-ui", "orders-api", "unknown")))
                .extracting(owner -> owner.system().name(), SystemOwner::owned)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Orders", 2),
                        org.assertj.core.groups.Tuple.tuple("Billing", 1));
    }

    /**
     * A system whose components the model does not know has no link, even where an architecture system carries
     * its name: the two sources may mean different systems by it.
     */
    @Test
    void ownersOf_whenNoComponentIsKnown_thenNoLinkEvenWhereTheNameMatches() {
        Models models = models(new EnvironmentModel(MAIN, model(
                system("Shipping", List.of(component("shipping-api")), List.of(), List.of()))));

        assertThat(models.ownersOf(List.of("shipping-worker"))).isEmpty();
        assertThat(models.ownersOf(List.of())).isEmpty();
    }

    @Test
    void ownerOf_withoutAModel_thenNoOwner() {
        assertThat(models().ownerOf("orders-api")).isEmpty();
        assertThat(models(new EnvironmentModel(MAIN, ArchitectureModel.of(List.of()))).ownerOf(" ")).isEmpty();
    }

    @Test
    void architectureSiteOf_whenTheDefaultSiteDocumentsTheSystems_thenItIsTheOne() {
        List<Site> sites = sites(Map.of("handbook", SystemDocumentationContent.SOURCE_ID,
                Site.DEFAULT_SITE, SystemDocumentationContent.SOURCE_ID));

        assertThat(DeploymentLogArchitecture.architectureSiteOf(sites)).get().extracting(Site::id)
                .isEqualTo(Site.DEFAULT_SITE);
    }

    @Test
    void architectureSiteOf_whenTheDefaultSiteDoesNot_thenTheFirstThatDoesInConfigurationOrder() {
        Map<String, String> configured = new LinkedHashMap<>();
        configured.put(Site.DEFAULT_SITE, StaticSiteContent.SOURCE_ID);
        configured.put("landscape", SystemDocumentationContent.SOURCE_ID);
        configured.put("archive", SystemDocumentationContent.SOURCE_ID);

        assertThat(DeploymentLogArchitecture.architectureSiteOf(sites(configured))).get().extracting(Site::id)
                .isEqualTo("landscape");
    }

    @Test
    void architectureSiteOf_whenNoSiteDocumentsTheSystems_thenNone() {
        assertThat(DeploymentLogArchitecture.architectureSiteOf(sites(Map.of("handbook",
                StaticSiteContent.SOURCE_ID)))).isEmpty();
    }

    private static Models models(EnvironmentModel... environments) {
        return new Models(List.of(environments));
    }

    private static List<Site> sites(Map<String, String> contentBySite) {
        Map<String, SiteProperties.Site> configured = new LinkedHashMap<>();
        contentBySite.forEach((id, content) -> {
            SiteProperties.Site site = new SiteProperties.Site();
            site.setTitle(id);
            site.setPerEnvironment(false);
            site.setContent(content);
            configured.put(id, site);
        });
        SiteProperties properties = new SiteProperties();
        properties.setSites(configured);
        return new DocumentationSites(properties).all();
    }
}
