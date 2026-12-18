package ch.admin.bit.jeap.doc.sitegenerator;

import ch.admin.bit.jeap.doc.domain.ArchitectureImportProperties;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.PublicationProperties;
import ch.admin.bit.jeap.doc.domain.ReactionNetworkPublication;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.ComponentType;
import ch.admin.bit.jeap.doc.domain.architecture.DatabaseSchema;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedComponent;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedMessageVersion;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem;
import ch.admin.bit.jeap.doc.domain.architecture.MessageKind;
import ch.admin.bit.jeap.doc.domain.architecture.MessageSchema;
import ch.admin.bit.jeap.doc.domain.architecture.MessageVersionSchemas;
import ch.admin.bit.jeap.doc.domain.architecture.ObservedReactions;
import ch.admin.bit.jeap.doc.domain.architecture.PublishedReactions;
import ch.admin.bit.jeap.doc.domain.architecture.RelationKind;
import ch.admin.bit.jeap.doc.domain.architecture.RestApiOverview;
import ch.admin.bit.jeap.doc.domain.architecture.SystemRelation;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureArtifact;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureArtifactRef;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureImportKind;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureSnapshot;
import ch.admin.bit.jeap.doc.domain.architecture.imports.MessageVersionRef;
import ch.admin.bit.jeap.doc.domain.architecture.view.ReactionView;
import ch.admin.bit.jeap.doc.domain.architecture.view.ViewExclusions;
import ch.admin.bit.jeap.doc.domain.custom.CustomDocumentation;
import ch.admin.bit.jeap.doc.domain.custom.CustomProperties;
import ch.admin.bit.jeap.doc.domain.custom.CustomProvenance;
import ch.admin.bit.jeap.doc.domain.custom.CustomSet;
import ch.admin.bit.jeap.doc.domain.custom.CustomSetKey;
import ch.admin.bit.jeap.doc.domain.custom.CustomSubject;
import ch.admin.bit.jeap.doc.domain.custom.Microsite;
import ch.admin.bit.jeap.doc.domain.port.CustomDocumentationRepository;
import ch.admin.bit.jeap.doc.domain.upload.SourceFormat;
import ch.admin.bit.jeap.doc.domain.upload.SubjectKind;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureArtifactContent;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureArtifactRepository;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelSource;
import ch.admin.bit.jeap.doc.domain.port.BuildMetrics;
import ch.admin.bit.jeap.doc.domain.port.MessageSchemaRepository;
import ch.admin.bit.jeap.doc.domain.template.GenerationContext;
import ch.admin.bit.jeap.doc.domain.template.ReactionDocumentationLinks;
import ch.admin.bit.jeap.doc.domain.template.StructureChapter;
import ch.admin.bit.jeap.doc.domain.template.StructureTemplate;
import ch.admin.bit.jeap.doc.domain.template.StructureTemplates;
import ch.admin.bit.jeap.doc.domain.template.SystemDocumentation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What the pages a system gets say, apart from what a template writes into them.
 */
class SystemPagesTest {

    private static final Instant GENERATED_AT = Instant.parse("2026-08-28T06:05:02Z");

    /**
     * When the content of the landscape was imported. A week before the build, because the architecture
     * repository has not changed since - every import in between found it unchanged and wrote nothing.
     */
    private static final Instant CONTENT_IMPORTED_AT = Instant.parse("2026-08-21T05:45:00Z");

    /** When the architecture repository was last read successfully, which is a different question. */
    private static final Instant LAST_SUCCESSFUL_IMPORT = Instant.parse("2026-08-28T05:45:00Z");

    @TempDir
    Path directory;

    /**
     * A template is allowed to write nothing, and a link to a page nothing wrote fails the whole site build:
     * the site is generated with {@code onBrokenLinks: 'throw'}. So the landing page links to the subtrees
     * that exist rather than to the templates that are registered.
     */
    @Test
    void write_whenATemplateWritesNothing_thenTheLandingPageDoesNotLinkToIt() throws IOException {
        SystemPages pages = pagesWith(new SilentTemplate());

        pages.write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        String landingPage = Files.readString(directory.resolve("systems").resolve("orders")
                .resolve("index.md"));
        assertThat(landingPage).doesNotContain("/systems/orders/silence/")
                .describedAs("with nothing to link to there is no section either")
                .doesNotContain("## Documentation");
    }

    @Test
    void write_whenAnAliasOnlyRepeatsTheName_thenTheLandingPageLeavesItOut() throws IOException {
        pagesWith(new SilentTemplate()).write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(Files.readString(directory.resolve("systems").resolve("orders").resolve("index.md")))
                .contains("| Also known as | `order-desk` |");
    }

    /**
     * The root page lists the system's components, each linking to its page in the template that wrote one - so a
     * reader stays on the site rather than having only the excerpts' links into other sites.
     */
    @Test
    void write_thenTheLandingPageListsTheComponentsWithALinkToTheirPage() throws IOException {
        pagesWith(new WritingTemplate()).write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        String landingPage = Files.readString(directory.resolve("systems").resolve("orders").resolve("index.md"));
        assertThat(landingPage).contains("## Components")
                .contains("| Component | Type | Description |")
                .contains("[orders-intake](/systems/orders/written/orders-intake/)");
        assertThat(landingPage.indexOf("## Components")).isGreaterThan(landingPage.indexOf("| Commands |"))
                .isLessThan(landingPage.indexOf("```jeap-excerpts"));
        assertThat(landingPage).describedAs("its few headings need no table of contents beside its tables")
                .contains("hide_table_of_contents: true");
    }

    /** A template that wrote nothing for the system has no page to link, so the name stands alone. */
    @Test
    void write_whenNoTemplateWroteAComponentPage_thenTheComponentIsListedWithoutALink() throws IOException {
        pagesWith(new SilentTemplate()).write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        String landingPage = Files.readString(directory.resolve("systems").resolve("orders").resolve("index.md"));
        assertThat(landingPage).contains("## Components").contains("| orders-intake |")
                .doesNotContain("](/systems/orders/written/orders-intake/)");
    }

    /**
     * The live excerpts are asked for by a placeholder below the facts and before the documentation, holding the
     * model's names only - so what is deployed and how the system scores changes no page.
     */
    @Test
    void write_thenTheLandingPageAsksForTheExcerptsOfTheSystemsComponents() throws IOException {
        pagesWith(new WritingTemplate()).write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        String landingPage = Files.readString(directory.resolve("systems").resolve("orders").resolve("index.md"));
        assertThat(landingPage).contains("""
                ```jeap-excerpts
                {"page": "system", "system": "ORDERS", "environment": "prod", "components": ["orders-intake"]}
                ```""");
        assertThat(landingPage.indexOf("```jeap-excerpts")).isGreaterThan(landingPage.indexOf("| Commands |"))
                .isLessThan(landingPage.indexOf("## Documentation"));
    }

    @Test
    void write_whenATemplateWritesASubtree_thenTheLandingPageLinksToIt() throws IOException {
        SystemPages pages = pagesWith(new WritingTemplate());

        pages.write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(Files.readString(directory.resolve("systems").resolve("orders").resolve("index.md")))
                .contains("## Documentation")
                .contains("/systems/orders/written/");
    }

    /**
     * What a generated page names as its source: the import <b>its content came from</b>, out of the same
     * snapshot as the content, and not the last import that ran. The two are different whenever the last run
     * found the landscape unchanged and wrote nothing - which, for a landscape nobody is changing, is every run
     * for weeks.
     */
    @Test
    void write_whenTheLastImportFoundTheLandscapeUnchanged_thenThePagesNameTheImportTheContentIsFrom()
            throws IOException {
        RecordingTemplate template = new RecordingTemplate();

        pagesWith(template).write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(template.context).isNotNull();
        assertThat(template.context.modelImportedAt()).isEqualTo(CONTENT_IMPORTED_AT);
        assertThat(template.context.generatedAt()).isEqualTo(GENERATED_AT);
    }

    @Test
    void write_thenTheComponentsLeftOutOfTheViewsReachTheTemplate() throws IOException {
        RecordingTemplate template = new RecordingTemplate();
        GeneratorProperties properties = new GeneratorProperties();
        properties.setViewExcludedComponents(List.of("orders-mock"));
        SystemPages pages = new SystemPages(new OneSystem(), NoMessageSchemas.INSTANCE,
                NoArchitectureArtifacts.INSTANCE, NoArchitectureArtifacts.INSTANCE, new NoCustomDocumentation(), NoCustomStorage.INSTANCE,
                new CustomProperties(), new StructureTemplates(List.of(template)), properties,
                new ArchitectureImportProperties(), BuildMetrics.NONE, null);

        pages.write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(template.context.viewExclusions().excludesComponent("orders-mock")).isTrue();
        assertThat(template.context.viewExclusions().excludesComponent("orders-intake")).isFalse();
    }

    /**
     * <b>And so do the relations left out.</b> A component named by one of them keeps its box - the worst a
     * wrong entry can do is hide an arrow - which is the whole difference to the property beside it.
     */
    @Test
    void write_thenTheRelationsLeftOutOfTheViewsReachTheTemplate() throws IOException {
        RecordingTemplate template = new RecordingTemplate();
        GeneratorProperties properties = new GeneratorProperties();
        GeneratorProperties.ExcludedRelationProperties entry = new GeneratorProperties.ExcludedRelationProperties();
        entry.setProvider("orders-archrepo");
        entry.setPath("/api/dbschemas");
        properties.setViewExcludedRelations(List.of(entry));
        SystemPages pages = new SystemPages(new OneSystem(), NoMessageSchemas.INSTANCE,
                NoArchitectureArtifacts.INSTANCE, NoArchitectureArtifacts.INSTANCE, new NoCustomDocumentation(), NoCustomStorage.INSTANCE,
                new CustomProperties(), new StructureTemplates(List.of(template)), properties,
                new ArchitectureImportProperties(), BuildMetrics.NONE, null);

        pages.write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        ViewExclusions exclusions = template.context.viewExclusions();
        assertThat(exclusions.excludes(new SystemRelation(RelationKind.REST_API, "orders", "orders-intake",
                "orders", "orders-archrepo", null, "POST", "/api/dbschemas/", null))).isTrue();
        assertThat(exclusions.excludesComponent("orders-archrepo"))
                .describedAs("it removes arrows, never boxes")
                .isFalse();
        assertThat(exclusions.excludesRelationsOf("orders-archrepo"))
                .describedAs("and the component's own page says so")
                .isTrue();
    }

    /**
     * What the run counted, for the page that describes the documentation: the numbers come off the landscape
     * this build has just generated from, rather than from three queries for something already in hand.
     */
    @Test
    void write_thenItAnswersWhatTheEnvironmentsModelContributed() throws IOException {
        Optional<EnvironmentModel> model = pagesWith(new SilentTemplate())
                .write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(model).isPresent();
        assertThat(model.orElseThrow().systemCount()).isEqualTo(1);
        assertThat(model.orElseThrow().modelSystems())
                .describedAs("what the landscape holds, which the page describing the documentation says")
                .isEqualTo(1);
        assertThat(model.orElseThrow().systems())
                .describedAs("the systems themselves, because the shell's sidebar lists them and they are "
                             + "built as parts of their own - the name as the model spells it, the path as "
                             + "the slug does")
                .extracting(EnvironmentModel.DocumentedSystemEntry::label,
                        EnvironmentModel.DocumentedSystemEntry::path)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("ORDERS", "/systems/orders/"));
        assertThat(model.orElseThrow().importedAt()).isEqualTo(CONTENT_IMPORTED_AT);
    }

    /**
     * <b>A system only the uploads know is published, so it has to be reachable.</b> It gets its part, its
     * tree and its landing page like any other - and before this it was linked from nowhere: not from the
     * systems index, not from the shell's sidebar, not from the footer. Reachable only by typing its URL.
     */
    @Test
    void write_whenASystemIsOnlyDocumented_thenTheIndexAndTheNavigationNameIt() throws IOException {
        SystemPages pages = pagesWithDocumented(new SilentTemplate(), "shipping");

        Optional<EnvironmentModel> model =
                pages.write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        String index = Files.readString(directory.resolve("systems").resolve("index.md"));
        assertThat(index)
                .describedAs("the index lists it, with no counts - the model holds none to count")
                .contains("/systems/shipping/")
                .contains("The architecture model of this environment does not hold this system.");
        assertThat(model.orElseThrow().systems())
                .describedAs("and the shell's sidebar and the footer read this list")
                .extracting(EnvironmentModel.DocumentedSystemEntry::path)
                .contains("/systems/shipping/");
        assertThat(model.orElseThrow().modelSystems())
                .describedAs("the landscape is still one system large; the tree documents two")
                .isEqualTo(1);
        assertThat(model.orElseThrow().systemCount()).isEqualTo(2);
    }

    /** And it is written, not only listed: a link to a page nothing wrote fails the whole site build. */
    @Test
    void write_whenASystemIsOnlyDocumented_thenItsTreeIsWritten() throws IOException {
        pagesWithDocumented(new WritingTemplate(), "shipping")
                .write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        Path landingPage = directory.resolve("systems").resolve("shipping").resolve("index.md");
        assertThat(landingPage).exists();
        assertThat(Files.readString(landingPage))
                .describedAs("its name is its slug, because nothing else knows how it is spelled")
                .contains("title: \"shipping\"")
                .describedAs("and it names no architecture repository, because it read none for this system")
                .contains("doc_source: \"doc-service\"")
                .contains("The architecture model of this environment does not hold this system.");
    }

    /**
     * <b>A microsite stays in what the template is handed.</b> It has no page rows, so a documentation narrowed
     * to the Markdown sets would tell the template that a system documented only by a microsite has no chapter,
     * and the page framing the microsite would be written nowhere.
     */
    @Test
    void write_whenASystemIsDocumentedOnlyByAMicrosite_thenTheTemplateIsHandedTheMicrosite() throws IOException {
        RecordingTemplate template = new RecordingTemplate();
        CustomSubject atlas = new CustomSubject("default", SubjectKind.SYSTEM, "atlas", null);
        CustomSet microsite = new CustomSet(1L, new CustomSetKey("default", SubjectKind.SYSTEM, "atlas", null,
                SourceFormat.HTML, template.id(), "8-crosscutting-concepts", "reference"), "Reference", 1L,
                "current/x", "abc", 1, new CustomProvenance("atlas-docs", "main", "cafe", Instant.EPOCH, null,
                Instant.EPOCH), List.of());
        CustomDocumentationRepository documentation = new NoCustomDocumentation() {
            @Override
            public CustomDocumentation of(String site, String system) {
                return system.equals("atlas") ? new CustomDocumentation(List.of(microsite))
                        : CustomDocumentation.nothing();
            }

            @Override
            public List<CustomSubject> subjectsOf(String site) {
                return List.of(atlas);
            }
        };

        new SystemPages(new NoArchitectureModel(), NoMessageSchemas.INSTANCE, NoArchitectureArtifacts.INSTANCE,
                NoArchitectureArtifacts.INSTANCE, documentation, NoCustomStorage.INSTANCE, new CustomProperties(),
                new StructureTemplates(List.of(template)), new GeneratorProperties(),
                new ArchitectureImportProperties(), BuildMetrics.NONE, null)
                .write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(template.system.slug()).isEqualTo("atlas");
        assertThat(template.system.customChaptersOfTheSystem()).containsExactly("8-crosscutting-concepts");
        assertThat(template.system.custom().micrositesOf(atlas, template.id(), "8-crosscutting-concepts"))
                .extracting(Microsite::topic).containsExactly("reference");
    }

    /**
     * An instance with no architecture repository at all is a legitimate one, and everything it publishes was
     * uploaded. Nothing on such a site may fail to link the documentation it carries.
     */
    @Test
    void write_whenNothingReadsAModel_thenTheDocumentedSystemsAreStillTheNavigation() throws IOException {
        Optional<EnvironmentModel> model = NoArchitectureModel
                .systemPagesWithDocumented(new WritingTemplate(), "shipping")
                .write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(model).isPresent();
        assertThat(model.orElseThrow().systems())
                .extracting(EnvironmentModel.DocumentedSystemEntry::label,
                        EnvironmentModel.DocumentedSystemEntry::path)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("shipping", "/systems/shipping/"));
        assertThat(model.orElseThrow().modelSystems())
                .describedAs("no landscape was read, so it contributed nothing")
                .isZero();
    }

    /**
     * An environment that reads no architecture model has nothing to say about how many systems there are, and
     * a zero would say the landscape is empty rather than that it was never looked at.
     */
    @Test
    void write_whenNoArchitectureRepositoryIsConfigured_thenNothingRatherThanZero() throws IOException {
        Optional<EnvironmentModel> model = NoArchitectureModel.systemPages(null)
                .write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(model).isEmpty();
    }

    /**
     * The schemas are read <b>per system</b> and joined onto the versions of that system's messages, so that a
     * landscape's renderings are never all held while the site generator runs.
     * <p>
     * The fixture spells the system {@code ORDERS} against a slug of {@code orders} and the stub answers with
     * {@code orderspaidevent} against a model that says {@code OrdersPaidEvent}: the two halves are keyed by two
     * different exports of the same upstream, so a join that matched exactly, or on the slug, would quietly
     * find nothing here - and every page would be written complete and without a schema on it.
     */
    @Test
    void write_thenEachSystemsSchemasAreReadForThatSystemAndJoinedOntoItsVersions() throws IOException {
        RecordingTemplate template = new RecordingTemplate();
        RecordingSchemas schemas = new RecordingSchemas();
        new SystemPages(new OneSystem(), schemas, NoArchitectureArtifacts.INSTANCE,
                NoArchitectureArtifacts.INSTANCE, new NoCustomDocumentation(), NoCustomStorage.INSTANCE, new CustomProperties(),
                new StructureTemplates(List.of(template)),
                new GeneratorProperties(), new ArchitectureImportProperties(),
                BuildMetrics.NONE, null).write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(schemas.asked).describedAs("one read, by the model's own spelling of the system name")
                .containsExactly("prod ORDERS");
        assertThat(template.system).isNotNull();
        assertThat(template.system.model().orElseThrow().messages()).singleElement().satisfies(message ->
                assertThat(message.versions()).singleElement().satisfies(version -> {
                    assertThat(version.version()).isEqualTo("1.0.0");
                    assertThat(version.compatibilityMode()).isEqualTo("BACKWARD");
                    assertThat(version.value().resolvedSchema()).isEqualTo("string orderId;");
                }));
    }

    @Test
    void shellKeepsAlternativeDocumentationDestinationsFromTwoTemplates() throws IOException {
        var first = new RecordingTemplate();
        var alternative = new SilentTemplate() {
            @Override public String id() { return "alternative"; }
            @Override public ReactionDocumentationLinks reactionDocumentationLinks(ReactionView destinations, GenerationContext context) {
                return new ReactionDocumentationLinks(List.of(new ReactionDocumentationLinks.ComponentLink(
                        "orders", "orders-intake", "/systems/orders/alternative/")), List.of());
            }
        };
        var snapshot = new PublishedReactions(
                new ObservedReactions(List.of(), List.of(), List.of(), List.of()),
                GENERATED_AT, List.of(), List.of(), true);
        var shell = new SitePart(PartKey.shellOf("default"), "shell", "", false, List.of("prod"), List.of());
        var forward = pagesWith(first, alternative).write("default", "prod", shell, "/", directory.resolve("first"), GENERATED_AT, Optional.of(snapshot));
        var reverse = pagesWith(alternative, first).write("default", "prod", shell, "/", directory.resolve("reverse"), GENERATED_AT, Optional.of(snapshot));
        assertThat(forward.orElseThrow().reactionLinks().componentLinks()).containsExactly(
                new ReactionDocumentationLinks.ComponentLink("orders", "orders-intake", "/systems/orders/alternative/", "alternative"),
                new ReactionDocumentationLinks.ComponentLink("orders", "orders-intake", "/systems/orders/custom/", "silence"));
        assertThat(reverse.orElseThrow().reactionLinks()).isEqualTo(forward.orElseThrow().reactionLinks());
    }

    @Test
    void shellWriterPublishesTemplateDocumentationDestinationsForEachEnvironment() throws IOException {
        var site = new Site("handbook", "Documentation", null, null, null, "jeap", List.of(
                new SiteEnvironment("prod", "PROD", "Production", 1, true, false),
                new SiteEnvironment("dev", "DEV", "Development", 2, false, true)), true, true);
        var shell = new SitePart(PartKey.shellOf(site.id()), "shell", "", false,
                List.of("prod", "dev"), List.of());
        var event = new ObservedReactions.ObservedMessage(
                new ObservedReactions.Identity("MESSAGE", "paid"), "OrdersPaidEvent", null);
        var reaction = new ObservedReactions.ObservedReaction(
                new ObservedReactions.Identity("REACTION", "intake"), "orders-intake", BigDecimal.ONE);
        var graph = new ObservedReactions(List.of(event), List.of(reaction), List.of(
                new ObservedReactions.ObservedTrigger(event.identity(), reaction.identity())), List.of());
        var snapshot = new PublishedReactions(graph, GENERATED_AT, List.of(
                new PublishedReactions.Ownership(reaction.identity(), "ORDERS", "orders-intake")), List.of(), true);
        var networks = mock(ReactionNetworkPublication.class);
        when(networks.read("prod")).thenReturn(Optional.of(snapshot));
        when(networks.read("dev")).thenReturn(Optional.of(snapshot));
        var template = new SilentTemplate() {
            @Override
            public ReactionDocumentationLinks reactionDocumentationLinks(ReactionView destinations, GenerationContext context) {
                assertThat(destinations.components()).singleElement().satisfies(component ->
                        assertThat(component.component()).isEqualTo("orders-intake"));
                return new ReactionDocumentationLinks(List.of(new ReactionDocumentationLinks.ComponentLink(
                        "orders", "orders-intake", context.linkPrefix() + "systems/orders/custom/intake/")),
                        List.of(new ReactionDocumentationLinks.InterfaceLink(
                                "EVENT", "OrdersPaidEvent", context.linkPrefix() + "systems/orders/custom/paid/")));
            }
        };
        var publication = new PublicationProperties();
        publication.setUrl("https://doc.example.ch");
        var urls = new SiteUrls(publication, "");
        var writer = new SystemDocumentationWriter(pagesWith(urls, template), new ReactionNetworkFiles(networks), networks);

        writer.write(site, shell, directory, GENERATED_AT);

        var json = JsonMapper.builder().build();
        for (var environment : Map.of("prod", "/site/handbook/", "dev", "/site/handbook/dev/").entrySet()) {
            String tree = environment.getKey().equals("prod") ? "static" : "static/dev";
            var published = json.readTree(Files.readAllBytes(directory.resolve(tree + "/reaction-graph.json")));
            assertThat(published.path("environment").asString()).isEqualTo(environment.getKey());
            assertThat(published.path("documentation")).isEqualTo(json.readTree("""
                    {
                      "componentLinks": [{"system":"orders","component":"orders-intake",
                        "href":"%ssystems/orders/custom/intake/","templateId":"silence"}],
                      "interfaceLinks": [{"kind":"EVENT","name":"OrdersPaidEvent",
                        "href":"%ssystems/orders/custom/paid/","templateId":"silence"}]
                    }
                    """.formatted(environment.getValue(), environment.getValue())));
            verify(networks).read(environment.getKey());
        }
    }

    @Test
    void fullSnapshotAloneSuppliesReactionPagesTablesAndImportTime() throws IOException {
        var template = new RecordingTemplate();
        var event = new ObservedReactions.ObservedMessage(
                new ObservedReactions.Identity("MESSAGE", "opaque:event"),
                "OrdersPaidEvent", "express");
        var reaction = new ObservedReactions.ObservedReaction(
                new ObservedReactions.Identity("REACTION", "opaque:reaction"),
                "orders-intake", new BigDecimal("1.5"));
        var graph = new ObservedReactions(List.of(event), List.of(reaction), List.of(
                new ObservedReactions.ObservedTrigger(event.identity(), reaction.identity())), List.of());
        var importedAt = GENERATED_AT.minusSeconds(1234);
        var snapshot = new PublishedReactions(graph, importedAt, List.of(
                new PublishedReactions.Ownership(reaction.identity(), "ORDERS", "orders-intake")), List.of(), true);

        var result = pagesWith(template).write("default", "prod", wholeSite(), "/", directory, GENERATED_AT, Optional.of(snapshot));
        assertThat(result.orElseThrow().reactionLinks()).isEqualTo(template.links.forTemplate(template.id()));
        assertThat(template.destinations.components()).singleElement().satisfies(component ->
                assertThat(component.component()).isEqualTo("orders-intake"));
        assertThat(template.linkContext.model()).isSameAs(template.context.model());
        var shell = new SitePart(PartKey.shellOf("default"), "shell", "", false, List.of("prod"), List.of());
        var shellModel = pagesWith(template).write("default", "prod", shell, "/", directory.resolve("shell"), GENERATED_AT, Optional.of(snapshot));
        assertThat(shellModel.orElseThrow().reactionLinks()).isEqualTo(template.links.forTemplate(template.id()));

        var reactions = template.context.reactions();
        assertThat(reactions.importedAt()).isEqualTo(importedAt);
        assertThat(reactions.hasReactionsOfTheSystem()).isTrue();
        assertThat(reactions.ofComponent("orders-intake").rows()).singleElement().satisfies(row -> {
            assertThat(row.reaction()).isEqualTo(reaction.identity());
            assertThat(row.median()).isEqualByComparingTo("1.5");
        });
        assertThat(reactions.ofMessage("OrdersPaidEvent")).singleElement()
                .satisfies(variant -> assertThat(variant.variant()).isEqualTo("express"));
    }

    /** A version nothing was replicated for is left exactly as the model had it. */
    @Test
    void write_whenNothingWasReplicated_thenTheVersionsAreLeftAsTheyAre() throws IOException {
        RecordingTemplate template = new RecordingTemplate();
        new SystemPages(new OneSystem(), NoMessageSchemas.INSTANCE, NoArchitectureArtifacts.INSTANCE,
                NoArchitectureArtifacts.INSTANCE, new NoCustomDocumentation(), NoCustomStorage.INSTANCE, new CustomProperties(),
                new StructureTemplates(List.of(template)),
                new GeneratorProperties(), new ArchitectureImportProperties(),
                BuildMetrics.NONE, null).write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(template.system.model().orElseThrow().messages()).singleElement().satisfies(message ->
                assertThat(message.versions()).singleElement().satisfies(version -> {
                    assertThat(version.version()).isEqualTo("1.0.0");
                    assertThat(version.hasSchemas()).isFalse();
                }));
    }

    /**
     * The artifacts are read <b>one component and one kind at a time</b> and joined onto that component, so
     * that neither a landscape's nor a system's worth of specifications is ever held at once. A specification
     * may be eight megabytes, and the model a build holds stays in memory until the generator has finished.
     * <p>
     * <b>Addressed by the model's own spellings</b>, {@code ORDERS} and {@code orders-intake}, which the
     * lookup then folds - the stub has the artifact under {@code ORDERS-INTAKE}, the way the replication
     * stored it. An address built from the slug, or a lookup that matched exactly, would find nothing, and
     * every page would come out complete and without a schema or an API on it.
     */
    @Test
    void write_thenTheArtifactsAreReadOneComponentAtATimeAndJoinedOntoIt() throws IOException {
        RecordingTemplate template = new RecordingTemplate();
        RecordingArtifacts artifacts = new RecordingArtifacts();

        new SystemPages(new OneSystem(), NoMessageSchemas.INSTANCE, artifacts, artifacts,
                new NoCustomDocumentation(), NoCustomStorage.INSTANCE, new CustomProperties(),
                new StructureTemplates(List.of(template)), new GeneratorProperties(),
                new ArchitectureImportProperties(), BuildMetrics.NONE, null)
                .write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(artifacts.asked)
                .describedAs("one lookup per component and kind, by the model's own spelling of both names")
                .containsExactly("prod DATABASE_SCHEMA ORDERS/orders-intake",
                        "prod OPENAPI_SPEC ORDERS/orders-intake");
        assertThat(template.system.model().orElseThrow().components()).singleElement().satisfies(component -> {
            assertThat(component.schema()).isNotNull();
            assertThat(component.schema().name()).isEqualTo("orders_db");
            assertThat(component.api()).isNotNull();
            assertThat(component.api().version()).isEqualTo("2.4.0");
        });
    }

    /**
     * A component whose artifacts were never replicated - new, or missed by a run that hit its deadline -
     * is left as the model had it. It keeps its pages and carries no schema and no API, so a replication that
     * is behind never costs a page.
     */
    @Test
    void write_whenNoArtifactWasReplicated_thenTheComponentsAreLeftAsTheyAre() throws IOException {
        RecordingTemplate template = new RecordingTemplate();

        pagesWith(template).write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(template.system.model().orElseThrow().components()).singleElement().satisfies(component -> {
            assertThat(component.artifacts()).isNull();
            assertThat(component.schema()).isNull();
            assertThat(component.api()).isNull();
        });
    }

    /**
     * An artifact that cannot be read costs its own page and nothing else. There is no {@code try} around
     * the generation of a site, so one that threw here would end the documentation of every system of the
     * environment.
     */
    @Test
    void write_whenAnArtifactCannotBeRead_thenTheComponentSimplyCarriesNone() throws IOException {
        RecordingTemplate template = new RecordingTemplate();
        RecordingArtifacts unreadable = new RecordingArtifacts();
        unreadable.readable = false;

        new SystemPages(new OneSystem(), NoMessageSchemas.INSTANCE, unreadable, unreadable,
                new NoCustomDocumentation(), NoCustomStorage.INSTANCE, new CustomProperties(),
                new StructureTemplates(List.of(template)), new GeneratorProperties(),
                new ArchitectureImportProperties(), BuildMetrics.NONE, null)
                .write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(template.system.model().orElseThrow().components()).singleElement().satisfies(component -> {
            assertThat(component.name()).isEqualTo("orders-intake");
            assertThat(component.schema()).isNull();
            assertThat(component.api()).isNull();
        });
    }

    /**
     * A component the replication holds nothing for is left as the model had it - it keeps its pages and
     * simply carries no schema and no API, which is why a replication that is behind never costs a page.
     */
    @Test
    void write_whenTheReplicationHoldsNothingForTheComponent_thenItIsLeftAsItIs() throws IOException {
        RecordingTemplate template = new RecordingTemplate();
        RecordingArtifacts other = new RecordingArtifacts();
        other.stored = "orders-risk";

        new SystemPages(new OneSystem(), NoMessageSchemas.INSTANCE, other, other,
                new NoCustomDocumentation(), NoCustomStorage.INSTANCE, new CustomProperties(),
                new StructureTemplates(List.of(template)), new GeneratorProperties(),
                new ArchitectureImportProperties(), BuildMetrics.NONE, null)
                .write("default", "prod", wholeSite(), "/", directory, GENERATED_AT);

        assertThat(other.asked).describedAs("it is still asked for, once per kind")
                .containsExactly("prod DATABASE_SCHEMA ORDERS/orders-intake",
                        "prod OPENAPI_SPEC ORDERS/orders-intake");
        assertThat(template.system.model().orElseThrow().components()).singleElement().satisfies(component -> {
            assertThat(component.artifacts()).isNull();
            assertThat(component.schema()).isNull();
            assertThat(component.api()).isNull();
        });
    }

    /** The same, with one system documented that the architecture model does not hold. */
    private SystemPages pagesWithDocumented(StructureTemplate template, String slug) {
        return new SystemPages(new OneSystem(), NoMessageSchemas.INSTANCE, NoArchitectureArtifacts.INSTANCE,
                NoArchitectureArtifacts.INSTANCE, new OneDocumentedSystem(slug), NoCustomStorage.INSTANCE, new CustomProperties(),
                new StructureTemplates(List.of(template)),
                new GeneratorProperties(), new ArchitectureImportProperties(),
                BuildMetrics.NONE, null);
    }

    private SystemPages pagesWith(StructureTemplate... templates) {
        return pagesWith(null, templates);
    }

    private SystemPages pagesWith(SiteUrls urls, StructureTemplate... templates) {
        return new SystemPages(new OneSystem(), NoMessageSchemas.INSTANCE, NoArchitectureArtifacts.INSTANCE,
                NoArchitectureArtifacts.INSTANCE, new NoCustomDocumentation(), NoCustomStorage.INSTANCE, new CustomProperties(),
                new StructureTemplates(List.of(templates)),
                new GeneratorProperties(), new ArchitectureImportProperties(),
                BuildMetrics.NONE, urls);
    }

    /**
     * A landscape of exactly one system and a second one beside it - which is what makes a read per system
     * tell itself apart from a read per environment.
     */
    private static final class TwoSystems implements ArchitectureModelSource {

        private final OneSystem orders = new OneSystem();

        @Override
        public Optional<Instant> lastSuccessfulImportAt(String environment) {
            return orders.lastSuccessfulImportAt(environment);
        }

        @Override
        public boolean isConfiguredFor(String environment) {
            return true;
        }

        @Override
        public Optional<String> sourceUrlOf(String environment) {
            return orders.sourceUrlOf(environment);
        }

        @Override
        public List<String> systemSlugsOf(String environment) {
            return read(environment).model().systems().stream()
                    .map(DocumentedSystem::slug).sorted().toList();
        }

        @Override
        public ArchitectureSnapshot read(String environment) {
            ArchitectureSnapshot orderly = orders.read(environment);
            List<DocumentedSystem> systems = new ArrayList<>(orderly.model().systems());
            systems.add(new DocumentedSystem("SHIPPING", "shipping", null, List.of(), null,
                    List.of(new DocumentedComponent("shipping-dispatch", "shipping-dispatch", null,
                            ComponentType.BACKEND_SERVICE, null, null, null, List.of(), null, null, null)),
                    List.of(), List.of()));
            return new ArchitectureSnapshot(ArchitectureModel.of(systems), orderly.importedAt());
        }
    }

    /** A landscape of exactly one system, so the assertions are about the pages and not about the model. */
    private static final class OneSystem implements ArchitectureModelSource {

        @Override
        public Optional<Instant> lastSuccessfulImportAt(String environment) {
            return Optional.of(LAST_SUCCESSFUL_IMPORT);
        }

        @Override
        public boolean isConfiguredFor(String environment) {
            return true;
        }

        @Override
        public Optional<String> sourceUrlOf(String environment) {
            return Optional.of("https://archrepo");
        }

        @Override
        public List<String> systemSlugsOf(String environment) {
            return read(environment).model().systems().stream()
                    .map(DocumentedSystem::slug).sorted().toList();
        }

        @Override
        public ArchitectureSnapshot read(String environment) {
            return new ArchitectureSnapshot(
                    ArchitectureModel.of(List.of(new DocumentedSystem("ORDERS", "orders", null, List.of("orders", "order-desk"), null,
                            List.of(new DocumentedComponent("orders-intake", "orders-intake", null,
                                    ComponentType.BACKEND_SERVICE, null, null, null, List.of(), null, null,
                                    null)),
                            List.of(), List.of(new ch.admin.bit.jeap.doc.domain.architecture
                            .DocumentedMessage("OrdersPaidEvent", "orders-paid-event",
                            MessageKind.EVENT, null, "orders.paid",
                            null, null, null,
                            List.of(DocumentedMessageVersion
                                    .of("1.0.0")),
                            List.of()))))),
                    CONTENT_IMPORTED_AT);
        }
    }

    /** A template with nothing to say about this system, which is a legitimate template. */
    private static class SilentTemplate implements StructureTemplate {
        @Override
        public Set<String> allowedFileExtensions() {
            return Set.of("md");
        }


        @Override
        public String id() {
            return "silence";
        }

        @Override
        public String systemPathSegment() {
            return "silence";
        }

        @Override
        public String systemLabel() {
            return "Silence";
        }

        @Override
        public String componentPathSegment() {
            return "silence";
        }

        @Override
        public String componentLabel() {
            return "Silence";
        }

        @Override
        public String libraryPathSegment() {
            return "library-architecture";
        }

        @Override
        public String libraryLabel() {
            return "Library Architecture";
        }

        @Override
        public List<StructureChapter> chapters() {
            return List.of();
        }

        @Override
        public void writeSystem(SystemDocumentation system, GenerationContext context, Path systemDirectory)
                throws IOException {
            // Nothing to document, so nothing is written and no folder appears.
        }
    }

    private static final class WritingTemplate extends SilentTemplate {

        @Override
        public String id() {
            return "written";
        }

        @Override
        public String systemPathSegment() {
            return "written";
        }

        @Override
        public String systemLabel() {
            return "Written";
        }

        @Override
        public void writeSystem(SystemDocumentation system, GenerationContext context, Path systemDirectory)
                throws IOException {
            Path own = systemDirectory.resolve(systemPathSegment());
            Files.createDirectories(own);
            Files.writeString(own.resolve("index.md"), "# Written\n");
        }

        @Override
        public Optional<String> componentPage(ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem system,
                                              DocumentedComponent component) {
            return Optional.of("/systems/" + system.slug() + "/written/" + component.slug() + "/");
        }
    }

    /** A template that keeps the context it was handed, so the provenance of a page can be asserted. */
    private static final class RecordingTemplate extends SilentTemplate {

        private GenerationContext context;
        private SystemDocumentation system;
        private ReactionView destinations;
        private GenerationContext linkContext;
        private final ReactionDocumentationLinks links = new ReactionDocumentationLinks(List.of(
                new ReactionDocumentationLinks.ComponentLink("orders", "orders-intake", "/systems/orders/custom/")), List.of());

        @Override
        public ReactionDocumentationLinks reactionDocumentationLinks(ReactionView destinations, GenerationContext context) {
            this.destinations = destinations;
            this.linkContext = context;
            return links;
        }

        @Override
        public void writeSystem(SystemDocumentation system, GenerationContext context, Path systemDirectory) {
            this.context = context;
            this.system = system;
        }
    }

    /** The replicated schemas of one system, and a note of which system was asked for. */
    private static final class RecordingSchemas implements MessageSchemaRepository {

        private final List<String> asked = new ArrayList<>();

        @Override
        public List<MessageVersionRef> findRefs(String environment) {
            return List.of();
        }

        /**
         * The row is spelled the way the <b>replication</b> stores it, never the way the caller asked - the two
         * halves come from two exports of the same upstream and need not agree on case. Echoing the argument
         * back would let this stub pass a join that matched on the wrong field, or on the wrong case.
         */
        @Override
        public List<MessageVersionSchemas> findAll(String environment, String system) {
            asked.add(environment + " " + system);
            return List.of(new MessageVersionSchemas(environment, "orders", "orderspaidevent", "1.0.0",
                    "BACKWARD", "0.9.0", null,
                    new MessageSchema("Value.avdl", "https://registry/Value.avdl", "string orderId;"),
                    "\"sha256:one\"", GENERATED_AT));
        }

        @Override
        public void store(MessageVersionSchemas schemas) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void confirm(String environment, String system, String message, String version,
                            Instant checkedAt) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void remove(Collection<MessageVersionRef> versions) {
            throw new UnsupportedOperationException();
        }
    }

    /**
     * The replicated artifact of one component, and a note of what was asked for.
     * <p>
     * It stands in for both halves of the reading, so that a test about the join has one place to look. Like
     * the database it replaces it answers <b>one artifact per lookup</b> - a whole system's worth of
     * specifications is never in memory at once - and it folds the component name the way the unique index
     * does, because the model and these rows carry the spellings of two exports of one upstream.
     */
    private static final class RecordingArtifacts implements ArchitectureArtifactRepository,
            ArchitectureArtifactContent {

        private final List<String> asked = new ArrayList<>();

        /** Whether the bytes read back are what the format says, which decides whether a page gets them. */
        private boolean readable = true;

        /** The component the replication has an artifact for, spelled the way <b>it</b> stores it. */
        private String stored = "ORDERS-INTAKE";

        @Override
        public List<ArchitectureArtifactRef> findRefs(String environment, ArchitectureImportKind kind) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ArchitectureArtifact> find(String environment, ArchitectureImportKind kind,
                                                   String system, String componentName) {
            asked.add(environment + " " + kind + " " + system + "/" + componentName);
            if (!stored.equalsIgnoreCase(componentName)) {
                return Optional.empty();
            }
            return Optional.of(new ArchitectureArtifact(environment, kind, "orders", stored, "1",
                    "\"sha256:one\"", new byte[]{'{', '}'}, 2, GENERATED_AT, GENERATED_AT));
        }

        @Override
        public void store(ArchitectureArtifact artifact) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void confirm(String environment, ArchitectureImportKind kind, String system,
                            String componentName, Instant checkedAt) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void remove(Collection<ArchitectureArtifactRef> stored) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int removeOrphans(String environment) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<DatabaseSchema> databaseSchema(ArchitectureArtifact artifact) {
            return readable
                    ? Optional.of(new DatabaseSchema("orders_db", "1.2.3", List.of()))
                    : Optional.empty();
        }

        @Override
        public Optional<RestApiOverview> restApi(ArchitectureArtifact artifact) {
            return readable
                    ? Optional.of(new RestApiOverview("2.4.0", "https://orders.example.ch/api", List.of()))
                    : Optional.empty();
        }
    }

    /** The part that carries the whole of one environment, systems and all. */
    private static SitePart wholeSite() {
        return new SitePart(PartKey.shellOf("default"), "the site itself", "", true, List.of("prod"),
                List.of());
    }
}
