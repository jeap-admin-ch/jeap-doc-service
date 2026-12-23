package ch.admin.bit.jeap.doc.web.site;

import ch.admin.bit.jeap.doc.domain.ArchitectureImportProperties;
import ch.admin.bit.jeap.doc.domain.BuildProperties;
import ch.admin.bit.jeap.doc.domain.DocumentationProvenance;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.PublicationProperties;
import ch.admin.bit.jeap.doc.domain.ReactionNetworkPublication;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.SystemSitePartition;
import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.ComponentType;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedComponent;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedMessage;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem;
import ch.admin.bit.jeap.doc.domain.architecture.MessageKind;
import ch.admin.bit.jeap.doc.domain.architecture.RelationKind;
import ch.admin.bit.jeap.doc.domain.architecture.RestApiOperation;
import ch.admin.bit.jeap.doc.domain.architecture.SystemRelation;
import ch.admin.bit.jeap.doc.domain.architecture.Team;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportKind;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportState;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureSnapshot;
import ch.admin.bit.jeap.doc.domain.custom.CustomProperties;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureArtifactContent;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureArtifactRepository;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureImportRepository;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelSource;
import ch.admin.bit.jeap.doc.domain.port.BuildMetrics;
import ch.admin.bit.jeap.doc.domain.port.DisplayReads;
import ch.admin.bit.jeap.doc.domain.port.MessageSchemaRepository;
import ch.admin.bit.jeap.doc.domain.template.StructureTemplates;
import ch.admin.bit.jeap.doc.domain.upload.UploadProperties;
import ch.admin.bit.jeap.doc.sitegenerator.AboutThisDocumentation;
import ch.admin.bit.jeap.doc.sitegenerator.BuildWorkspaces;
import ch.admin.bit.jeap.doc.sitegenerator.DocusaurusSiteBuilder;
import ch.admin.bit.jeap.doc.sitegenerator.GenerationFingerprint;
import ch.admin.bit.jeap.doc.sitegenerator.GeneratorProperties;
import ch.admin.bit.jeap.doc.sitegenerator.NodeProcess;
import ch.admin.bit.jeap.doc.sitegenerator.ReactionNetworkFiles;
import ch.admin.bit.jeap.doc.sitegenerator.SiteSources;
import ch.admin.bit.jeap.doc.sitegenerator.SiteTemplate;
import ch.admin.bit.jeap.doc.sitegenerator.SiteUrls;
import ch.admin.bit.jeap.doc.sitegenerator.SystemDocumentationWriter;
import ch.admin.bit.jeap.doc.sitegenerator.SystemPages;
import ch.admin.bit.jeap.doc.template.arc42.Arc42Template;
import ch.admin.bit.jeap.doc.web.site.browser.NoCustomDocumentation;
import ch.admin.bit.jeap.doc.web.site.browser.NoCustomStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.core.io.DefaultResourceLoader;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * <b>Which parts a landscape change republishes</b>, decided the way the runner decides it: by the digest of
 * what the real writers put into each part.
 * <p>
 * An import asks for every part of the site, and a part whose digest equals the published one is not
 * generated. So which parts a change republishes is exactly the set of parts whose digest it moves. That set
 * is asserted here per change, over the real partition, the real system pages and the real arc42 template;
 * only the site generator is left out. {@code LandscapeChainIT} runs one of these changes through Docusaurus and
 * the object storage, which is what shows that a part skipped by its digest keeps being served.
 * <p>
 * The run before and the run after differ in their build, their time and their import, as two real runs do.
 * That is what makes "nothing changed" mean the timestamps of a run are taken out of the digest.
 */
class PartDigestTest {

    private static final String ENVIRONMENT = "lab";
    private static final Instant IMPORTED_BEFORE = Instant.parse("2026-11-02T08:00:00Z");
    private static final Instant IMPORTED_AFTER = Instant.parse("2026-11-02T09:00:00Z");
    private static final Instant GENERATED_BEFORE = Instant.parse("2026-11-02T08:30:00Z");
    private static final Instant GENERATED_AFTER = Instant.parse("2026-11-02T09:30:00Z");

    @TempDir
    Path workspaces;

    private final StoredLandscape landscape = new StoredLandscape();
    private Site site;
    private SystemSitePartition partition;
    private DocusaurusSiteBuilder builder;
    private long nextBuildId = 1;

    /** A landscape change, and the parts it republishes and retires. */
    enum Change {

        NOTHING(systems -> systems, Set.of(), Set.of()),

        // The shell too: the page about the documentation counts the components of every environment.
        A_COMPONENT_APPEARS_IN_A_SYSTEM_NOTHING_RELATES_TO(
                systems -> replace(systems, tariffs(component("tariffs-table"), component("tariffs-registry"))),
                Set.of("system-tariffs", "shell"), Set.of()),

        // Declared by orders and drawn by tariffs as well: a relation has two ends.
        A_RELATION_APPEARS(
                systems -> replace(systems, orders(relation("shipping"), relation("tariffs"))),
                Set.of("system-orders", "system-tariffs"), Set.of()),

        // A part nothing was ever published for, and the index that lists it.
        A_SYSTEM_JOINS(
                systems -> add(systems, system("returns", "Takes the goods back", component("returns-desk"))),
                Set.of("system-returns", "shell"), Set.of()),

        // Its pages are left alone and its part is not built again: the index is all that moves.
        A_SYSTEM_NOTHING_RELATES_TO_LEAVES(
                systems -> remove(systems, "tariffs"),
                Set.of("shell"), Set.of("system-tariffs")),

        // And orders with it, whose relation pointed at the system that left.
        A_NEIGHBOUR_LEAVES(
                systems -> replace(remove(systems, "shipping"), orders()),
                Set.of("shell", "system-orders"), Set.of("system-shipping"));

        private final UnaryOperator<List<DocumentedSystem>> change;
        private final Set<String> republished;
        private final Set<String> retired;

        Change(UnaryOperator<List<DocumentedSystem>> change, Set<String> republished, Set<String> retired) {
            this.change = change;
            this.republished = republished;
            this.retired = retired;
        }
    }

    @BeforeEach
    void setUp() {
        SiteProperties siteProperties = siteProperties();
        DocumentationSites sites = new DocumentationSites(siteProperties);
        site = sites.find("landscape").orElseThrow();
        partition = new SystemSitePartition(landscape, new NoCustomDocumentation());

        PublicationProperties publication = new PublicationProperties();
        publication.setUrl("https://doc.example.ch");
        SiteUrls urls = new SiteUrls(publication, "");
        StructureTemplates templates = new StructureTemplates(List.of(new Arc42Template()));
        // Nothing replicated beyond the model: the artifacts and schemas are the same before and after, so
        // they cannot move a digest either way.
        SystemPages pages = new SystemPages(landscape, mock(MessageSchemaRepository.class),
                mock(ArchitectureArtifactRepository.class), mock(ArchitectureArtifactContent.class),
                new NoCustomDocumentation(), new NoCustomStorage(), new CustomProperties(), templates,
                new GeneratorProperties(), new ArchitectureImportProperties(), BuildMetrics.NONE, urls);
        BuildProperties buildProperties = new BuildProperties();
        buildProperties.setWorkspaceDirectory(workspaces);
        SiteSources sources = new SiteSources(urls, new DefaultResourceLoader(),
                List.of(new SystemDocumentationWriter(pages,
                        new ReactionNetworkFiles(mock(ReactionNetworkPublication.class)),
                        mock(ReactionNetworkPublication.class))),
                sites, partition, buildProperties, provenance(siteProperties, templates),
                new AboutThisDocumentation(), publication);
        builder = new DocusaurusSiteBuilder(buildProperties, new BuildWorkspaces(buildProperties),
                new SiteTemplate(), new NodeProcess(buildProperties), sources, new GenerationFingerprint(
                        new SiteTemplate(), buildProperties, new NodeProcess(buildProperties),
                        new BuildWorkspaces(buildProperties)));
    }

    @ParameterizedTest
    @EnumSource(Change.class)
    void aLandscapeChange_thenExactlyThePartsWhoseContentMovedAreRepublished(Change change) {
        landscape.store(baseline(), IMPORTED_BEFORE);
        Map<String, String> before = digestsOfEveryPart(GENERATED_BEFORE);

        landscape.store(change.change.apply(baseline()), IMPORTED_AFTER);
        Map<String, String> after = digestsOfEveryPart(GENERATED_AFTER);

        assertThat(after.entrySet()).filteredOn(part -> !part.getValue().equals(before.get(part.getKey())))
                .extracting(Map.Entry::getKey)
                .describedAs("the parts whose digest moved, which are the ones generated again")
                .containsExactlyInAnyOrderElementsOf(change.republished);
        assertThat(before.keySet()).filteredOn(part -> !after.containsKey(part))
                .describedAs("the parts the site no longer has, which nothing builds again")
                .containsExactlyInAnyOrderElementsOf(change.retired);
    }

    /**
     * What every part of the site hashes to, keyed by part. Each part is prepared as the runner prepares it
     * and discarded without generating.
     */
    private Map<String, String> digestsOfEveryPart(Instant generatedAt) {
        Map<String, String> digests = new LinkedHashMap<>();
        for (SitePart part : partition.partsOf(site)) {
            long buildId = nextBuildId++;
            digests.put(part.id(), builder.prepare(buildId, site, part, generatedAt).digest());
            builder.discard(buildId);
        }
        return digests;
    }

    /**
     * The landscape {@code LandscapeChainIT} starts from: orders publishes an event shipping consumes, and
     * tariffs exchanges nothing with anything. Without tariffs, "only what changed" and "everything" would
     * look the same.
     */
    private static List<DocumentedSystem> baseline() {
        return List.of(orders(relation("shipping")),
                system("shipping", "Sends the goods out", component("shipping-gateway")),
                tariffs(component("tariffs-table")));
    }

    private static DocumentedSystem orders(SystemRelation... relations) {
        DocumentedComponent intake = new DocumentedComponent("orders-intake", "orders-intake", "Takes payments in",
                ComponentType.BACKEND_SERVICE, null, "DEPLOYMENT_LOG", null,
                List.of(new RestApiOperation("GET", "/api/orders")), null, null, null);
        DocumentedMessage accepted = new DocumentedMessage("OrdersPaymentAcceptedEvent",
                "orders-payment-accepted-event", MessageKind.EVENT, "internal", "orders-payment",
                "The payment was accepted.", null, null, List.of(), List.of());
        return new DocumentedSystem("orders", "orders", "Takes orders and follows them through", List.of(),
                new Team("Team Blue", "blue@example.com", null, null),
                List.of(intake, component("orders-quiet")), List.of(relations), List.of(accepted));
    }

    private static DocumentedSystem tariffs(DocumentedComponent... components) {
        return system("tariffs", "Knows what things cost", components);
    }

    private static DocumentedSystem system(String name, String description, DocumentedComponent... components) {
        return new DocumentedSystem(name, name, description, List.of(), null, List.of(components), List.of(),
                List.of());
    }

    private static DocumentedComponent component(String name) {
        return new DocumentedComponent(name, name, null, ComponentType.BACKEND_SERVICE, null, "DEPLOYMENT_LOG",
                null, List.of(), null, null, null);
    }

    /** The event orders publishes, consumed by the gateway of the given system. */
    private static SystemRelation relation(String consumerSystem) {
        return new SystemRelation(RelationKind.EVENT, consumerSystem, consumerSystem + "-gateway", "orders",
                "orders-intake", "OrdersPaymentAcceptedEvent", null, null, null);
    }

    private static List<DocumentedSystem> replace(List<DocumentedSystem> systems, DocumentedSystem replacement) {
        return systems.stream().map(system -> system.slug().equals(replacement.slug()) ? replacement : system)
                .toList();
    }

    private static List<DocumentedSystem> add(List<DocumentedSystem> systems, DocumentedSystem added) {
        List<DocumentedSystem> more = new ArrayList<>(systems);
        more.add(added);
        return more;
    }

    private static List<DocumentedSystem> remove(List<DocumentedSystem> systems, String slug) {
        return systems.stream().filter(system -> !system.slug().equals(slug)).toList();
    }

    /** A site of its own with one environment, as {@code LandscapeChainIT} configures it. */
    private static SiteProperties siteProperties() {
        SiteProperties.Environment lab = new SiteProperties.Environment();
        lab.setId(ENVIRONMENT);
        lab.setShortName("LAB");
        lab.setLabel("The Laboratory");
        lab.setMain(true);
        lab.setLatest(true);
        SiteProperties.Site landscape = new SiteProperties.Site();
        landscape.setTitle("The Landscape");
        landscape.setEnvironments(List.of(lab));
        SiteProperties properties = new SiteProperties();
        properties.getSites().put("landscape", landscape);
        return properties;
    }

    /** The facts the page about the documentation prints, over imports that have never run. */
    private DocumentationProvenance provenance(SiteProperties siteProperties, StructureTemplates templates) {
        ArchitectureImportRepository imports = mock(ArchitectureImportRepository.class);
        when(imports.state(anyString(), any())).thenAnswer(call ->
                ArchitectureImportState.none(call.getArgument(0), call.<ArchitectureImportKind>getArgument(1)));
        DisplayReads reads = mock(DisplayReads.class);
        when(reads.importState(anyString(), any())).thenAnswer(call ->
                ArchitectureImportState.none(call.getArgument(0), call.<ArchitectureImportKind>getArgument(1)));
        return new DocumentationProvenance(new DocumentationSites(siteProperties), imports, reads, landscape,
                templates, new BuildProperties(), new ArchitectureImportProperties(), new UploadProperties(),
                new CustomProperties(), Clock.fixed(GENERATED_BEFORE, ZoneOffset.UTC));
    }

    /** What an import of the one environment stored last. */
    private static final class StoredLandscape implements ArchitectureModelSource {

        private ArchitectureSnapshot snapshot = ArchitectureSnapshot.empty();

        void store(List<DocumentedSystem> systems, Instant importedAt) {
            snapshot = new ArchitectureSnapshot(ArchitectureModel.of(systems), importedAt);
        }

        @Override
        public boolean isConfiguredFor(String environment) {
            return ENVIRONMENT.equals(environment);
        }

        @Override
        public Optional<String> sourceUrlOf(String environment) {
            return Optional.of("https://archrepo.example.ch");
        }

        @Override
        public Optional<Instant> lastSuccessfulImportAt(String environment) {
            return Optional.ofNullable(snapshot.importedAt());
        }

        @Override
        public ArchitectureSnapshot read(String environment) {
            return ENVIRONMENT.equals(environment) ? snapshot : ArchitectureSnapshot.empty();
        }

        @Override
        public List<String> systemSlugsOf(String environment) {
            return read(environment).model().systems().stream().map(DocumentedSystem::slug).sorted().toList();
        }
    }
}
