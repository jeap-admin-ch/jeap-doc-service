package ch.admin.bit.jeap.doc.template.arc42;

import ch.admin.bit.jeap.doc.domain.DisplayTime;
import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.ComponentType;
import ch.admin.bit.jeap.doc.domain.architecture.ContractRole;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedComponent;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedMessage;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedMessageVersion;
import ch.admin.bit.jeap.doc.domain.architecture.MessageSchema;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem;
import ch.admin.bit.jeap.doc.domain.architecture.MessageContract;
import ch.admin.bit.jeap.doc.domain.architecture.MessageKind;
import ch.admin.bit.jeap.doc.domain.architecture.RelationKind;
import ch.admin.bit.jeap.doc.domain.architecture.SystemRelation;
import ch.admin.bit.jeap.doc.domain.architecture.Team;
import ch.admin.bit.jeap.doc.domain.architecture.view.ReactionView;
import ch.admin.bit.jeap.doc.domain.template.DiagramLimits;
import ch.admin.bit.jeap.doc.domain.template.GenerationContext;
import ch.admin.bit.jeap.doc.domain.template.ReactionViews;
import ch.admin.bit.jeap.doc.domain.template.StructureChapter;
import ch.admin.bit.jeap.doc.domain.upload.SubjectKind;
import ch.admin.bit.jeap.doc.markdown.CategoryFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The whole tree of one system, written to disk and read back.
 * <p>
 * This is where the layout of the documentation is reviewed: what the assertions describe is what a reader
 * sees. It writes real files rather than asserting on strings in memory, because half of what can go wrong is
 * <i>which file, in which folder, under which name</i>.
 */
class Arc42SystemTreeTest {

    private static final Instant GENERATED_AT = Instant.parse("2026-08-28T06:05:02Z");
    private static final Instant MODEL_IMPORTED_AT = Instant.parse("2026-08-28T05:50:00Z");

    /**
     * The bounds the shipped defaults set: a hundred neighbouring systems, four names on an arrow, forty
     * sibling components on a component's context view and a hundred tables on an entity relationship
     * diagram. A case that is about a bound overrides the one it is about.
     */
    private static final DiagramLimits LIMITS = new DiagramLimits(100, 4, 40, 100, 200, 40, 20, 1000);

    @TempDir
    Path content;

    private Arc42Template template;
    private DocumentedSystem orders;
    private GenerationContext context;
    private Path systemDirectory;

    @BeforeEach
    void setUp() {
        template = new Arc42Template();
        orders = orders();
        ArchitectureModel model = ArchitectureModel.of(List.of(orders, shipping()));
        // A context path and an environment prefix, because that is what a deployment looks like and what a
        // diagram's own links have to carry - a Markdown link gets both added for it, a fenced one does not.
        context = new GenerationContext(model, "dev", "https://archrepo.example.com/archrepo",
                MODEL_IMPORTED_AT, GENERATED_AT, LIMITS, "/docs/dev/");
        systemDirectory = content.resolve("systems").resolve("orders");
    }

    /** When the graphs of these tests were imported, which the pages name. */
    private static final Instant REACTIONS_IMPORTED_AT = Instant.parse("2026-09-09T06:00:00Z");

    private void generate() throws IOException {
        template.writeSystem(Documented.of(orders), context, systemDirectory);
    }

    /**
     * The system's own tree. What a component hangs below its page is the subject of
     * {@link Arc42ComponentTreeTest}, and is left out here so that this list stays the URL layout of a
     * system - the two are asserted separately for the same reason they are written by two classes.
     */
    @Test
    void theTreeIsTheOneTheUrlLayoutPromises() throws IOException {
        // With reactions, because chapter 6 is part of the layout wherever something was observed.
        context = context.withReactions(reactionsOfOrders());

        generate();

        assertThat(filesOfTheSystemsOwnTree()).containsExactlyInAnyOrder(
                "system-architecture/_category_.json",
                "system-architecture/index.md",
                "system-architecture/1-intro/_category_.json",
                "system-architecture/1-intro/index.md",
                "system-architecture/3-context-and-scope/_category_.json",
                "system-architecture/3-context-and-scope/index.md",
                "system-architecture/3-context-and-scope/system-context-view.md",
                "system-architecture/5-building-block-view/_category_.json",
                "system-architecture/5-building-block-view/index.md",
                "system-architecture/5-building-block-view/whitebox-view.md",
                "system-architecture/5-building-block-view/components/_category_.json",
                "system-architecture/5-building-block-view/components/index.md",
                "system-architecture/5-building-block-view/components/orders-intake/_category_.json",
                "system-architecture/5-building-block-view/components/orders-intake/index.md",
                "system-architecture/5-building-block-view/components/orders-risk/_category_.json",
                "system-architecture/5-building-block-view/components/orders-risk/index.md",
                "system-architecture/5-building-block-view/events/_category_.json",
                "system-architecture/5-building-block-view/events/index.md",
                "system-architecture/5-building-block-view/events/orders-payment-accepted-event.md",
                "system-architecture/5-building-block-view/commands/_category_.json",
                "system-architecture/5-building-block-view/commands/index.md",
                "system-architecture/5-building-block-view/commands/orders-check-erp-availability-v2-command.md",
                "system-architecture/6-runtime-view/_category_.json",
                "system-architecture/6-runtime-view/index.md",
                "system-architecture/6-runtime-view/system-reactions.md");
    }

    /**
     * The eight chapters with nothing to generate are not created at all. An empty chapter claims there is
     * content when there is none, and the gap in the numbering is what tells a reader it is unwritten.
     */
    @Test
    void theChaptersWithNothingInThemAreNotCreated() throws IOException {
        generate();

        Path structure = systemDirectory.resolve("system-architecture");
        for (String chapter : List.of("2-constraints", "4-solution-strategy", "7-deployment-view",
                "8-crosscutting-concepts", "9-architecture-decision-records", "10-quality-requirements",
                "11-risks", "12-glossary")) {
            assertThat(structure.resolve(chapter)).describedAs(chapter).doesNotExist();
        }
    }

    /**
     * The number is stripped from the URL by the site generator, so the sidebar has to put it back - which is
     * what the category file is for.
     */
    @Test
    void everyChapterCarriesItsArc42NumberInTheSidebar() throws IOException {
        generate();

        assertThat(read("system-architecture/5-building-block-view/_category_.json"))
                .isEqualTo("""
                        {
                          "label": "5. Building Block View",
                          "position": 5
                        }
                        """);
        assertThat(read("system-architecture/_category_.json")).contains("\"label\": \"System Architecture\"");
        // Every group of chapter 5 has a position of its own: two equal ones would be ordered by their folder
        // names instead, and the components, the libraries, the events and the commands have an order.
        assertThat(read("system-architecture/5-building-block-view/components/_category_.json"))
                .contains("\"label\": \"Components\"", "\"position\": 2");
        assertThat(read("system-architecture/5-building-block-view/events/_category_.json"))
                .contains("\"label\": \"Events\"", "\"position\": 4");
        assertThat(read("system-architecture/5-building-block-view/commands/_category_.json"))
                .contains("\"label\": \"Commands\"", "\"position\": 5");
    }

    /**
     * <b>How far the sidebar is open, in one place.</b> Only the structure at the top of a system's sidebar
     * starts open. Everything below it is closed, and Docusaurus opens the path to the page the reader is on.
     */
    @Test
    void theSidebarStartsClosedBelowTheSystemsStructure() throws IOException {
        generate();

        assertThat(read("system-architecture/_category_.json"))
                .describedAs("the top of the sidebar, styled as a section title")
                .contains("\"collapsed\": false");
        for (String category : List.of("1-intro", "5-building-block-view", "5-building-block-view/components",
                "5-building-block-view/components/orders-intake",
                "5-building-block-view/components/orders-intake/component-architecture",
                "5-building-block-view/events")) {
            assertThat(read("system-architecture/" + category + "/_category_.json"))
                    .describedAs(category).doesNotContain("collapsed");
        }
    }

    @Test
    void chapterOne_carriesTheBasicInformationFromTheArchitectureModel() throws IOException {
        generate();

        assertThat(read("system-architecture/1-intro/index.md"))
                .contains("# 1. Introduction and Goals")
                .contains("Takes orders and follows them through")
                .contains("| Responsible team | [Team Blue](mailto:blue@example.com) |")
                .describedAs("an alias that only repeats the name is left out, and each alias is named once")
                .contains("| Also known as | `order-desk` |")
                .contains("doc_status: \"generated\"");
    }

    /**
     * arc42 is CC BY-SA, so it is credited - once, where a reader arrives to find out what this documentation
     * is, and on no other page of the site.
     */
    @Test
    void arc42IsCreditedOnChapterOneAndNowhereElse() throws IOException {
        generate();

        assertThat(read("system-architecture/1-intro/index.md"))
                .contains("Gernot Starke and Peter Hruschka")
                .contains("CC BY-SA 4.0");
        assertThat(everyPageBut("system-architecture/1-intro/index.md"))
                .noneMatch(page -> page.contains("CC BY-SA"));
    }

    /**
     * The source has to be recognizable on every page.
     */
    @Test
    void everyGeneratedPageSaysWhereItCameFrom() throws IOException {
        generate();

        assertThat(everyPageBut()).allSatisfy(page -> assertThat(page)
                .contains("doc_source: \"archrepo\"")
                .contains("doc_source_url: \"https://archrepo.example.com/archrepo\"")
                .contains("doc_environment: \"dev\"")
                .describedAs("in the front matter, which is where the site template reads it from - a "
                             + "page's own body says nothing about where it came from, because an uploaded "
                             + "page's body is copied byte for byte and could not")
                .contains("doc_status: \"generated\"")
                .doesNotContain(":::info[Generated page]"));
    }

    @Test
    void theContextViewIsAFencedDiagramAndATableOfNeighbours() throws IOException {
        generate();

        String page = read("system-architecture/3-context-and-scope/system-context-view.md");
        assertThat(page)
                .contains("```plantuml")
                .contains("@startuml")
                .contains("left to right direction")
                .contains("@enduml")
                .doesNotContain(".png")
                .doesNotContain(".svg")
                .contains("| From | To | Type | Interaction |")
                .contains("[shipping](/systems/shipping/)")
                // A Markdown link is rewritten on its way to the reader; a link inside a fence is not, so it has to
                // carry the base URL and the environment prefix already.
                .contains("[[/docs/dev/systems/shipping/]]");
    }

    @Test
    void theWhiteboxViewDrawsTheComponentsAndListsThem() throws IOException {
        generate();

        String page = read("system-architecture/5-building-block-view/whitebox-view.md");
        assertThat(page)
                .contains("# Whitebox View orders")
                .contains("```plantuml")
                .contains("package \"orders\"")
                .contains("| Component | Type | Owner | Description |")
                .contains("[orders-intake](/systems/orders/system-architecture/building-block-view/components/orders-intake/)")
                .contains("[[/docs/dev/systems/orders/system-architecture/building-block-view/components/orders-intake/]]")
                .contains("Backend Service")
                .describedAs("every architecture diagram is laid out left to right")
                .contains("left to right direction");
    }

    /** The opening paragraph is about the page, whatever the pictures did. */
    @Test
    void theWhiteboxPage_opensWithWhatItHoldsRatherThanWithWhatTheDiagramDraws() throws IOException {
        generate();

        assertThat(read("system-architecture/5-building-block-view/whitebox-view.md"))
                .contains("All components of `orders`, the relations between them, and what they exchange "
                          + "with other systems.")
                .describedAs("the clause about a neighbour belongs under the picture that draws one")
                .contains("as a single box - what is inside it is described in its own documentation.");
    }

    /**
     * <b>The middle band.</b> A picture whose shape is worth seeing and whose names make it unreadable is
     * drawn as one grey line per pair, and the page says so with both counts.
     */
    @Test
    void theWhiteboxView_whenThereAreMoreRelationsThanMayBeNamed_thenThePictureIsFoldedToItsShape()
            throws IOException {
        orders = wired();
        context = boundedBy(new DiagramLimits(100, 4, 40, 100, 200, 40, 1, 1000));

        generate();

        String page = read("system-architecture/5-building-block-view/whitebox-view.md");
        assertThat(page)
                .contains("-[#gray]-")
                .contains("Drawn as its shape only")
                .describedAs("both counts, because a grey line is not self-explanatory")
                .contains("relations folded into")
                .describedAs("and no arrow of a kind survives the fold")
                .doesNotContain("-[#green,dashed]->")
                .describedAs("the tables are the facts and are written whatever the picture did")
                .contains("| Component | Type | Owner | Description |")
                .contains("## Relations");
    }

    /**
     * <b>The ladder.</b> Where the whole picture is over the bound the boundary one is drawn instead, and
     * only the components that exchange something outside are in it.
     */
    @Test
    void theWhiteboxView_whenTheWholePictureIsTooLarge_thenTheBoundaryOneIsDrawnInstead() throws IOException {
        // Three relations together is over the bound; the two crossing the boundary are not.
        context = boundedBy(new DiagramLimits(100, 4, 40, 100, 200, 2, 2, 1000));

        generate();

        String page = read("system-architecture/5-building-block-view/whitebox-view.md");
        assertThat(page)
                .describedAs("the two relations together are over the bound, so only the boundary is drawn")
                .contains("## Across the system boundary")
                .doesNotContain("## With the neighbouring systems")
                .describedAs("the decomposition is within the bound and is drawn as it was")
                .contains("## Inside the system");
    }

    /** Over both bounds nothing is drawn, and the sentence says how much there was. */
    @Test
    void theWhiteboxView_whenNothingCanBeDrawn_thenThePageSaysSoAndKeepsItsTables() throws IOException {
        orders = wired();
        context = boundedBy(new DiagramLimits(100, 4, 40, 100, 200, 1, 1, 1000));

        generate();

        String page = read("system-architecture/5-building-block-view/whitebox-view.md");
        assertThat(page)
                .contains("No diagram is drawn for `orders`")
                .contains("components with")
                .describedAs("no fence at all, and no note about the neighbours either")
                .doesNotContain("```plantuml")
                .doesNotContain("Not every neighbour is drawn")
                .describedAs("and every fact is still on the page")
                .contains("| Component | Type | Owner | Description |")
                .contains("## Relations");
    }

    /**
     * A system whose every picture is over a bound of one: two relations inside it and two across its
     * boundary, so that the whole picture and the boundary one are both too large.
     */
    private static DocumentedSystem wired() {
        DocumentedSystem orders = orders();
        List<SystemRelation> relations = List.of(
                new SystemRelation(RelationKind.EVENT, "orders", "orders-risk", "orders", "orders-intake",
                        "OrdersPaymentAcceptedEvent", null, null, null),
                new SystemRelation(RelationKind.COMMAND, "orders", "orders-intake", "orders", "orders-risk",
                        "OrdersCheckErpAvailabilityV2Command", null, null, null),
                new SystemRelation(RelationKind.EVENT, "shipping", "shipping-gateway", "orders",
                        "orders-intake", "OrdersPaymentAcceptedEvent", null, null, null),
                new SystemRelation(RelationKind.COMMAND, "shipping", "shipping-gateway", "orders",
                        "orders-risk", "OrdersCheckErpAvailabilityV2Command", null, null, null));
        return new DocumentedSystem(orders.name(), orders.slug(), orders.description(), orders.aliases(),
                orders.team(), orders.components(), relations, orders.messages());
    }

    /** The same landscape over bounds of this case's own. */
    private GenerationContext boundedBy(DiagramLimits limits) {
        return new GenerationContext(ArchitectureModel.of(List.of(orders, shipping())), "dev",
                "https://archrepo.example.com/archrepo", MODEL_IMPORTED_AT, GENERATED_AT, limits,
                "/docs/dev/");
    }

    /**
     * Every relation the diagrams draw as an arrow, in full. It is what makes a summarized label honest: an
     * arrow reading <i>5 Events</i> hides five names, and criterion S-050 asks for them.
     */
    @Test
    void theWhiteboxViewListsEveryRelationAndLinksWhatTravels() throws IOException {
        generate();

        String page = read("system-architecture/5-building-block-view/whitebox-view.md");
        assertThat(page)
                .contains("## Relations")
                .contains("| From | To | Type | Interaction |")
                .contains("[orders-intake](/systems/orders/system-architecture/building-block-view/components/orders-intake/)")
                .contains("[shipping](/systems/shipping/)")
                .contains("| Event |")
                // The system defines this message, so the label is a link to its page in this very tree.
                .contains("[`OrdersPaymentAcceptedEvent`](/systems/orders/system-architecture/"
                          + "building-block-view/events/orders-payment-accepted-event/)");
    }

    /**
     * A component left out of the views by configuration has no box and no relation on the system's pages,
     * and its own page says why.
     */
    @Test
    void aComponentLeftOutOfTheViews_isNotDrawnOrListedAsARelationAndItsPageSaysSo() throws IOException {
        context = context.withViewExclusions(
                ch.admin.bit.jeap.doc.domain.architecture.view.ViewExclusions.excluding(
                        List.of("orders-risk")));

        generate();

        String whitebox = read("system-architecture/5-building-block-view/whitebox-view.md");
        assertThat(whitebox).doesNotContain("component \"orders-risk\"")
                .doesNotContain("## Inside the system")
                .describedAs("still listed as a component of the system")
                .contains("[orders-risk](/systems/orders/system-architecture/building-block-view/components/"
                          + "orders-risk/)");
        assertThat(whitebox.substring(whitebox.indexOf("## Relations")))
                .doesNotContain("orders-risk");
        assertThat(read("system-architecture/5-building-block-view/components/orders-risk/index.md"))
                .contains("left out of the diagrams and relations tables of other pages by configuration");
        assertThat(read("system-architecture/5-building-block-view/components/orders-intake/index.md"))
                .doesNotContain("by configuration");
    }

    /**
     * <b>A relation left out takes the arrow and leaves the box.</b> It is the difference to the property
     * beside it: the component is still drawn, still linked, and its own page says that some of its relations
     * are not on other pages.
     */
    @Test
    void aRelationLeftOutOfTheViews_isNotDrawnOrListedWhileItsComponentKeepsItsBox() throws IOException {
        ch.admin.bit.jeap.doc.domain.architecture.view.ExcludedRelation upload =
                ch.admin.bit.jeap.doc.domain.architecture.view.ExcludedRelation.of("orders-risk", null, null,
                        null, "OrdersPaymentAcceptedEvent");
        context = context.withViewExclusions(
                ch.admin.bit.jeap.doc.domain.architecture.view.ViewExclusions.excluding(List.of(),
                        List.of(upload)));

        generate();

        String whitebox = read("system-architecture/5-building-block-view/whitebox-view.md");
        assertThat(whitebox)
                .describedAs("the box stays, and so does the row of the components table")
                .contains("component \"orders-risk\"")
                .contains("[orders-risk](/systems/orders/system-architecture/building-block-view/components/"
                          + "orders-risk/)");
        assertThat(whitebox.substring(whitebox.indexOf("## Relations")))
                .describedAs("and the relation is off the table and off the picture")
                .doesNotContain("orders-risk");
        assertThat(read("system-architecture/5-building-block-view/components/orders-risk/index.md"))
                .contains("Some of this component's relations are left out of the diagrams and relations "
                          + "tables of other pages by configuration");
        assertThat(read("system-architecture/5-building-block-view/components/orders-intake/index.md"))
                .doesNotContain("by configuration");
    }

    /**
     * The label of a message another system defines stays plain code: this change adds no link of a kind the
     * pages did not have.
     */
    @Test
    void aRelationCarryingAMessageThisSystemDoesNotDefine_isNotLinked() throws IOException {
        generate();

        assertThat(read("system-architecture/5-building-block-view/whitebox-view.md"))
                .contains("| `ShippingArrangedEvent` |");
    }

    /**
     * Two diagrams of the same system: the decomposition on its own, which is what a reader of a large system
     * can take in, and the same components with the systems around them.
     */
    @Test
    void theWhiteboxViewDrawsTheSystemOnItsOwnAndWithItsNeighbours() throws IOException {
        generate();

        String page = read("system-architecture/5-building-block-view/whitebox-view.md");
        assertThat(page).contains("## Inside the system").contains("## With the neighbouring systems");
        assertThat(page.split("```plantuml", -1).length - 1).isEqualTo(2);
        // The first diagram has no box for a neighbour; the second has one.
        String inside = page.substring(page.indexOf("## Inside the system"),
                page.indexOf("## With the neighbouring systems"));
        assertThat(inside).contains("component \"orders-risk\"").doesNotContain("component \"shipping\"");
    }

    /**
     * A system whose components exchange nothing would get two diagrams of the same boxes, and the second of
     * them would say nothing the table does not.
     */
    @Test
    void whenNothingFlowsInsideTheSystem_thenOnlyTheDiagramWithTheNeighboursIsDrawn() throws IOException {
        DocumentedSystem lonely = new DocumentedSystem("lonely", "lonely", null, List.of(), null,
                List.of(new DocumentedComponent("lonely-service", "lonely-service", null,
                        ComponentType.BACKEND_SERVICE, null, null, null, List.of(), null, null, null)),
                List.of(new SystemRelation(RelationKind.EVENT, "shipping", "shipping-gateway", "lonely",
                        "lonely-service", "LonelyEvent", null, null, null)),
                List.of());
        GenerationContext landscape = new GenerationContext(
                ArchitectureModel.of(List.of(lonely, shipping())), "dev",
                "https://archrepo.example.com/archrepo", MODEL_IMPORTED_AT, GENERATED_AT, LIMITS,
                "/docs/dev/");

        template.writeSystem(Documented.of(lonely), landscape, content.resolve("systems").resolve("lonely"));

        String page = Files.readString(content.resolve(
                "systems/lonely/system-architecture/5-building-block-view/whitebox-view.md"));
        assertThat(page).doesNotContain("## Inside the system").contains("## With the neighbouring systems");
        assertThat(page.split("```plantuml", -1).length - 1).isEqualTo(1);
    }

    /**
     * An arrow that carries more names than the diagram can label reads as a count of what travels along it,
     * so that the diagram renders at all. Nothing is lost by it: the table of relations below names every one
     * of them, which is what criterion S-050 asks for.
     */
    @Test
    void aDiagramShowsACountWhereAnArrowCarriesMoreNamesThanItCanLabel() throws IOException {
        GenerationContext capped = new GenerationContext(context.model(), "dev",
                "https://archrepo.example.com/archrepo", MODEL_IMPORTED_AT, GENERATED_AT,
                new DiagramLimits(100, 0, 40, 100, 200, 40, 20, 1000), "/docs/dev/");

        template.writeSystem(Documented.of(orders), capped, systemDirectory);

        assertThat(read("system-architecture/5-building-block-view/whitebox-view.md"))
                .contains(" : 1 Event");
    }

    /**
     * The picture is cut, the facts are not: the page says <b>how many</b> neighbours it left out.
     * <p>
     * The number, not only the note. A format string concatenated in front of the literal
     * {@code .formatted(...)} is applied to only leaves the specifier on the page - which is what happened,
     * and what no assertion on the title alone could see.
     */
    @Test
    void theDiagramsSayWhenTheyLeaveANeighbourOut() throws IOException {
        GenerationContext narrow = new GenerationContext(context.model(), "dev",
                "https://archrepo.example.com/archrepo", MODEL_IMPORTED_AT, GENERATED_AT,
                new DiagramLimits(1, 4, 40, 100, 200, 40, 20, 1000), "/docs/dev/");
        DocumentedSystem crowded = new DocumentedSystem("orders", "orders", null, List.of(), null,
                orders.components(),
                List.of(new SystemRelation(RelationKind.EVENT, "shipping", "shipping-gateway", "orders",
                                "orders-intake", "OrdersPaymentAcceptedEvent", null, null, null),
                        new SystemRelation(RelationKind.EVENT, "zulu", "zulu-service", "orders",
                                "orders-intake", "OrdersOtherEvent", null, null, null)),
                List.of());
        GenerationContext landscape = new GenerationContext(
                ArchitectureModel.of(List.of(crowded, shipping(), new DocumentedSystem("zulu", "zulu", null,
                        List.of(), null, List.of(), List.of(), List.of()))),
                "dev", narrow.archRepoUrl(), MODEL_IMPORTED_AT, GENERATED_AT,
                new DiagramLimits(1, 4, 40, 100, 200, 40, 20, 1000), "/docs/dev/");

        template.writeSystem(Documented.of(crowded), landscape, systemDirectory);

        String page = read("system-architecture/5-building-block-view/whitebox-view.md");
        assertThat(page).contains(":::note[Not every neighbour is drawn]")
                .describedAs("how many were left out, and not the format specifier for it")
                .contains("One further system exchanges something with this one")
                .doesNotContain("%d")
                .describedAs("the count and the sentence agree - a bound is reached one system at "
                                    + "a time, so the singular is the case a reader meets first")
                .doesNotContain("1 further systems")
                .describedAs("the relation of the neighbour left out is still in the table")
                .contains("`OrdersOtherEvent`");

        // The context view is bounded by the same number and says so in its own words.
        String contextView = read("system-architecture/3-context-and-scope/system-context-view.md");
        assertThat(contextView).contains(":::note[Not every neighbour is drawn]")
                .contains("One further system exchanges something with this one")
                .doesNotContain("%d");
    }

    /** And with more than one left out the sentence is plural again, which is the other half of the rule. */
    @Test
    void theDiagramsSayHowManyNeighboursTheyLeaveOut() throws IOException {
        DocumentedSystem crowded = new DocumentedSystem("orders", "orders", null, List.of(), null,
                orders.components(),
                List.of(new SystemRelation(RelationKind.EVENT, "shipping", "shipping-gateway", "orders",
                                "orders-intake", "OrdersPaymentAcceptedEvent", null, null, null),
                        new SystemRelation(RelationKind.EVENT, "yankee", "yankee-service", "orders",
                                "orders-intake", "OrdersOtherEvent", null, null, null),
                        new SystemRelation(RelationKind.EVENT, "zulu", "zulu-service", "orders",
                                "orders-intake", "OrdersThirdEvent", null, null, null)),
                List.of());
        GenerationContext landscape = new GenerationContext(
                ArchitectureModel.of(List.of(crowded, shipping(),
                        new DocumentedSystem("yankee", "yankee", null, List.of(), null, List.of(), List.of(),
                                List.of()),
                        new DocumentedSystem("zulu", "zulu", null, List.of(), null, List.of(), List.of(),
                                List.of()))),
                "dev", "https://archrepo.example.com/archrepo", MODEL_IMPORTED_AT, GENERATED_AT,
                new DiagramLimits(1, 4, 40, 100, 200, 40, 20, 1000), "/docs/dev/");

        template.writeSystem(Documented.of(crowded), landscape, systemDirectory);

        assertThat(read("system-architecture/5-building-block-view/whitebox-view.md"))
                .contains("2 further systems exchange something with this one")
                .doesNotContain("%d");
    }

    @Test
    void aMessagePageCarriesItsMetadataItsVersionsAndItsContracts() throws IOException {
        generate();

        String page = read("system-architecture/5-building-block-view/commands/"
                           + "orders-check-erp-availability-v2-command.md");
        assertThat(page)
                .contains("# OrdersCheckErpAvailabilityV2Command")
                .contains("| Scope | internal |")
                .contains("| Topic | `orders-erp-command` |")
                .contains("## Versions")
                // A row per version, which the site builds from the directive.
                .contains("grouped-table")
                .contains("group[`1.0.0`]")
                .contains("## Sender Contracts")
                .contains("## Receiver Contracts")
                // No reactions section: nothing has been observed reacting to this command, and a section
                // saying so would be a page telling a reader about an absence.
                .doesNotContain("## Reactions");
    }

    /**
     * What the schemas look like on a page once a run has joined them in: a row per version, a sub-row per
     * schema, and in each the schema folded above its name and its compatibility.
     * <p>
     * Fenced as {@code java} on purpose - the rendering is not valid Avro IDL, and there is no language for
     * what it is.
     */
    @Test
    void aMessagePageCarriesTheSchemasOfEachVersionWhereTheyWereReplicated() throws IOException {
        DocumentedSystem withSchemas = orders.withMessages(orders.messages().stream()
                .map(message -> message.name().equals("OrdersCheckErpAvailabilityV2Command")
                        ? message.withVersions(List.of(replicated("1.0.0"), replicated("2.0.0")))
                        : message)
                .toList());

        template.writeSystem(Documented.of(withSchemas), context, systemDirectory);

        String page = read("system-architecture/5-building-block-view/commands/"
                           + "orders-check-erp-availability-v2-command.md");
        String versions = page.substring(page.indexOf("## Versions"), page.indexOf("## Sender Contracts"));
        assertThat(versions)
                .contains("::::::grouped-table")
                .contains(":::column[Version]")
                .contains(":::column[Schema]")
                .contains(":::::group[`1.0.0`]")
                .contains(":::::group[`2.0.0`]")
                .contains("""
                        ::::row[Key]

                        :::details[Schema]

                        ```java
                        string orderId; // key of 1.0.0
                        ```

                        :::

                        [Key1.0.0.avdl](https://registry/Key1.0.0.avdl)

                        ::::""")
                .contains("""
                        ::::row[Value]

                        :::details[Schema]

                        ```java
                        string orderId;
                        int total; // value of 1.0.0
                        ```

                        :::

                        [Value1.0.0.avdl](https://registry/Value1.0.0.avdl)

                        Avro Schema Compatibility with Version 0.9.0: **BACKWARD**

                        ::::""")
                .doesNotContain("### OrdersCheckErpAvailabilityV2Command");
        assertThat(versions.split("Avro Schema Compatibility", -1).length - 1)
                .describedAs("said once per version, in the value row").isEqualTo(2);
        assertThat(versions.split("```java", -1).length - 1)
                .describedAs("one fence per schema of each of the two versions").isEqualTo(4);
    }

    /**
     * <b>A schema URL is whatever the architecture repository stores.</b> One that cannot be a link - a space
     * in it, a scheme nobody follows - is shown rather than thrown on: {@code Md.link} refuses such a target by
     * throwing, and a throw here ends the generation of every system of the environment, not just this page.
     */
    @Test
    void aMessagePage_whenASchemaUrlCannotBeALink_thenItIsShownAsCodeRatherThanFailingTheRun() throws IOException {
        DocumentedMessageVersion malformed = new DocumentedMessageVersion("1.0.0", null, null,
                new MessageSchema("Key.avdl", "https://registry/Key of the order.avdl", "string orderId;"),
                new MessageSchema("Value.avdl", "javascript:alert(1)", "string orderId;"));
        DocumentedSystem withABadUrl = orders.withMessages(orders.messages().stream()
                .map(message -> message.name().equals("OrdersCheckErpAvailabilityV2Command")
                        ? message.withVersions(List.of(malformed))
                        : message)
                .toList());

        template.writeSystem(Documented.of(withABadUrl), context, systemDirectory);

        String page = read("system-architecture/5-building-block-view/commands/"
                           + "orders-check-erp-availability-v2-command.md");
        assertThat(page)
                .describedAs("the file name is what the reader wants from the cell, so it survives the bad URL")
                .contains("Key.avdl `https://registry/Key of the order.avdl`")
                .contains("Value.avdl `javascript:alert(1)`")
                .doesNotContain("](javascript:");
    }

    /**
     * <b>A blank URL is not a URL.</b> A schema whose registry URL is an empty string, with nothing replicated
     * and no compatibility on its version, used to leave its cell empty - and an empty cell fails the whole
     * part's build, which is the thing the test above exists to prevent.
     */
    @Test
    void aMessagePage_whenASchemaUrlIsBlank_thenTheNameIsStillShown() throws IOException {
        DocumentedMessageVersion blankUrl = new DocumentedMessageVersion("1.0.0", null, null,
                new MessageSchema("Key.avdl", "", null),
                new MessageSchema("", "  ", null));
        DocumentedSystem withABlankUrl = orders.withMessages(orders.messages().stream()
                .map(message -> message.name().equals("OrdersCheckErpAvailabilityV2Command")
                        ? message.withVersions(List.of(blankUrl))
                        : message)
                .toList());

        template.writeSystem(Documented.of(withABlankUrl), context, systemDirectory);

        assertThat(read("system-architecture/5-building-block-view/commands/"
                        + "orders-check-erp-availability-v2-command.md"))
                .contains("`Key.avdl`")
                .describedAs("a schema with no name of its own is still named")
                .contains("`schema`");
    }

    /** A version nothing was replicated for keeps its row, and the row says so. */
    @Test
    void aMessagePageWithoutReplicatedSchemas_showsItsVersionsAndNoSchemaSection() throws IOException {
        generate();

        String page = read("system-architecture/5-building-block-view/commands/"
                           + "orders-check-erp-availability-v2-command.md");
        assertThat(page)
                .contains("group[`1.0.0`]")
                .contains("No schema of this version is replicated.")
                .doesNotContain("```java")
                .doesNotContain(":::details");
    }

    /**
     * Guessing which side a component is on would be a wrong answer that looks right, and dropping the
     * contract would hide that the component is involved at all.
     */
    @Test
    void aContractWhoseRoleIsNotKnown_isShownRatherThanDropped() throws IOException {
        generate();

        assertThat(read("system-architecture/5-building-block-view/commands/"
                        + "orders-check-erp-availability-v2-command.md"))
                .contains("## Contracts With An Unrecognised Role")
                .contains("orders-audit");
    }

    /**
     * Two systems may each have a component of the same name. A contract that names its system links into
     * that system, whichever comes first in the landscape; one that names no system is not guessed at.
     */
    @Test
    void aContractLinksTheComponentOfTheSystemItNames_andIsNotGuessedAtWithoutOne() throws IOException {
        DocumentedComponent alphaWorker = new DocumentedComponent("shared-worker", "shared-worker", null,
                ComponentType.BACKEND_SERVICE, null, null, null, List.of(), null, null, null);
        DocumentedComponent betaWorker = new DocumentedComponent("shared-worker", "shared-worker", null,
                ComponentType.BACKEND_SERVICE, null, null, null, List.of(), null, null, null);
        DocumentedSystem alpha = new DocumentedSystem("alpha", "alpha", null, List.of(), null,
                List.of(alphaWorker), List.of(),
                List.of(new DocumentedMessage("AlphaThingDoneEvent", "alpha-thing-done-event",
                        MessageKind.EVENT, "internal", "alpha-topic", null, null, null, List.of(DocumentedMessageVersion.of("1.0.0")),
                        List.of(new MessageContract(ContractRole.PRODUCES, "shared-worker", "alpha",
                                        "alpha-topic", List.of("1.0.0")),
                                new MessageContract(ContractRole.CONSUMES, "shared-worker", "Beta-Alias",
                                        "alpha-topic", List.of("1.0.0")),
                                new MessageContract(ContractRole.CONSUMES, "shared-worker", null,
                                        "alpha-topic", List.of("1.0.0")),
                                new MessageContract(ContractRole.CONSUMES, "lonely-worker", null,
                                        "alpha-topic", List.of("1.0.0"))))));
        DocumentedSystem beta = new DocumentedSystem("beta", "beta", null, List.of("Beta-Alias"), null,
                List.of(betaWorker, new DocumentedComponent("lonely-worker", "lonely-worker", null,
                        ComponentType.BACKEND_SERVICE, null, null, null, List.of(), null, null, null)),
                List.of(), List.of());
        GenerationContext twoSystems = new GenerationContext(ArchitectureModel.of(List.of(alpha, beta)),
                "dev", "https://archrepo.example.com/archrepo", MODEL_IMPORTED_AT, GENERATED_AT, LIMITS,
                "/docs/dev/");

        template.writeSystem(Documented.of(alpha), twoSystems, content.resolve("systems").resolve("alpha"));

        String page = Files.readString(content.resolve(
                "systems/alpha/system-architecture/5-building-block-view/events/alpha-thing-done-event.md"));
        assertThat(page)
                .contains("[shared-worker](/systems/alpha/system-architecture/building-block-view/components/shared-worker/)")
                .contains("[shared-worker](/systems/beta/system-architecture/building-block-view/components/shared-worker/)")
                .contains("| `shared-worker` |")
                .contains("[lonely-worker](/systems/beta/system-architecture/building-block-view/components/lonely-worker/)");
    }

    /** The versions of a message are listed; the schemas behind them will come later. */
    @Test
    void aMessagePageListsItsVersions() throws IOException {
        generate();

        assertThat(read("system-architecture/5-building-block-view/events/orders-payment-accepted-event.md"))
                .contains("## Versions")
                .contains("`1.0.0`");
    }

    /**
     * <b>No reactions, no chapter 6.</b> A system nothing has been observed reacting to gets no page rather
     * than one saying it is empty - and on a platform whose observer has just been switched on, that is every
     * system.
     */
    @Test
    void theRuntimeView_whenNothingWasObserved_thenTheChapterIsNotWritten() throws IOException {
        generate();

        assertThat(Files.exists(systemDirectory.resolve("system-architecture/6-runtime-view"))).isFalse();
        assertThat(read("system-architecture/index.md"))
                .describedAs("and the landing page does not offer it").doesNotContain("Runtime View");
    }

    /** A stored graph with nothing in it is not content either, and reads exactly like having none. */
    @Test
    void theRuntimeView_whenTheGraphIsEmpty_thenTheChapterIsNotWritten() throws IOException {
        context = context.withReactions(ReactionViews.of(REACTIONS_IMPORTED_AT, ReactionView.empty(),
                Map.of(), Map.of()));

        generate();

        assertThat(Files.exists(systemDirectory.resolve("system-architecture/6-runtime-view"))).isFalse();
    }

    @Test
    void theRuntimeView_whenReactionsWereObserved_thenTheyAreDrawnAndListed() throws IOException {
        context = context.withReactions(reactionsOfOrders());

        generate();

        String page = read("system-architecture/6-runtime-view/system-reactions.md");
        assertThat(page)
                .contains("# System Reactions")
                .contains("```reaction-view")
                // The table is the complete list and the searchable one.
                .contains("| Trigger | Component | Action | Median per day |")
                .contains("`orders-intake`")
                .describedAs("a reaction nothing triggered shows the number the observer counted for it")
                .contains("| 9252 |")
                .doesNotContain("unknown")
                .describedAs("and it says the reactions were observed, not documented")
                .contains("Observed at runtime by the reaction observer");
        assertThat(read("system-architecture/index.md")).contains("Runtime View");
    }

    @Test
    void theRuntimeView_linksToAvailableComponentDocumentationInTheCurrentEnvironment() throws IOException {
        context = context.withReactions(reactionsOfOrders());

        generate();

        String page = java.net.URLDecoder.decode(java.net.URLDecoder.decode(
                read("system-architecture/6-runtime-view/system-reactions.md"), java.nio.charset.StandardCharsets.UTF_8),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(page).contains("kind=SYSTEM&system=orders")
                .contains("href=/docs/dev/systems/orders/system-architecture/building-block-view/"
                        + "components/orders-intake/component-architecture/runtime-view/component-reactions/")
                .doesNotContain("#graph?highlight-node=");
    }

    /** A message page is where a message's own reaction graph is drawn, and it names its own source there. */
    @Test
    void aMessagePage_whenReactionsWereObserved_thenItDrawsThemInASectionOfItsOwn() throws IOException {
        context = context.withReactions(reactionsOfOrders());

        generate();

        assertThat(read("system-architecture/5-building-block-view/events/orders-payment-accepted-event.md"))
                .contains("## Reactions")
                .contains("```reaction-view")
                .contains("Observed at runtime by the reaction observer");
    }

    /** A message nothing was observed reacting to says nothing about reactions at all. */
    @Test
    void aMessagePage_whenNothingWasObserved_thenItSaysNothingAboutReactions() throws IOException {
        generate();

        assertThat(read("system-architecture/5-building-block-view/events/orders-payment-accepted-event.md"))
                .doesNotContain("## Reactions");
    }

    /** Two variants of one message type are two graphs upstream, and two diagrams under two headings here. */
    @Test
    void aMessagePage_whenTheTypeHasVariants_thenEachIsItsOwnDiagram() throws IOException {
        ReactionView view = ReactionTestViews.orders();
        context = context.withReactions(ReactionViews.of(REACTIONS_IMPORTED_AT, ReactionView.empty(),
                Map.of(), Map.of("OrdersPaymentAcceptedEvent",
                        List.of(new ReactionViews.VariantView("", view),
                                new ReactionViews.VariantView("legacy", view)))));

        generate();

        assertThat(read("system-architecture/5-building-block-view/events/orders-payment-accepted-event.md"))
                .contains("### Variant legacy")
                .containsPattern("(?s)```reaction-view.*```reaction-view")
                .contains("message=OrdersPaymentAcceptedEvent&variant=&")
                .contains("message=OrdersPaymentAcceptedEvent&variant=legacy&")
                .doesNotContain("```dot");
    }

    /** Similar variant names remain distinct entry values. */
    @Test
    void aMessagePage_whenTwoVariantsSlugAlike_thenTheirEntryValuesRemainDistinct() throws IOException {
        ReactionView view = ReactionTestViews.orders();
        context = context.withReactions(ReactionViews.of(REACTIONS_IMPORTED_AT, ReactionView.empty(),
                Map.of(), Map.of("OrdersPaymentAcceptedEvent",
                        List.of(new ReactionViews.VariantView("a_b", view),
                                new ReactionViews.VariantView("a-b", view)))));

        generate();

        assertThat(read("system-architecture/5-building-block-view/events/orders-payment-accepted-event.md"))
                .contains("message=OrdersPaymentAcceptedEvent&variant=a_b&")
                .contains("message=OrdersPaymentAcceptedEvent&variant=a-b&");
    }

    /**
     * One message triggering one reaction of one of the system's components - as the system's own graph, and
     * as the graph of the message that triggered it.
     */
    private ReactionViews reactionsOfOrders() {
        ReactionView view = ReactionTestViews.orders();
        // The component's own view is part of it, as it is in a real run: a reaction is only a link where
        // this run wrote the page it would point at.
        return ReactionViews.of(REACTIONS_IMPORTED_AT, view, Map.of("orders-intake", view),
                Map.of("OrdersPaymentAcceptedEvent", List.of(new ReactionViews.VariantView("", view))));
    }

    /**
     * A run over an unchanged model produces an unchanged tree, or every build is a diff of nothing.
     */
    @Test
    void twoRunsOverOneModelProduceTheSameBytes() throws IOException {
        generate();
        String first = read("system-architecture/5-building-block-view/whitebox-view.md");
        generate();

        assertThat(read("system-architecture/5-building-block-view/whitebox-view.md")).isEqualTo(first);
    }

    /**
     * No content, no page. A system with no components, no messages and no neighbours gets chapter 1 and
     * nothing else, and nothing links to a chapter that was not written.
     */
    @Test
    void anEmptySystem_getsNoChapterItHasNothingFor() throws IOException {
        DocumentedSystem empty = new DocumentedSystem("lonely", "lonely", null, List.of(), null,
                List.of(), List.of(), List.of());
        GenerationContext emptyContext = new GenerationContext(ArchitectureModel.of(List.of(empty)), "dev",
                "https://archrepo.example.com/archrepo", MODEL_IMPORTED_AT, GENERATED_AT, LIMITS,
                "/docs/dev/");

        template.writeSystem(Documented.of(empty), emptyContext, content.resolve("systems").resolve("lonely"));

        Path structure = content.resolve("systems/lonely/system-architecture");
        assertThat(structure.resolve("1-intro/index.md")).exists();
        assertThat(structure.resolve("3-context-and-scope")).doesNotExist();
        assertThat(structure.resolve("5-building-block-view")).doesNotExist();
        assertThat(Files.readString(structure.resolve("index.md")))
                .doesNotContain("3. Context and Scope")
                .doesNotContain("5. Building Block View");
        assertThat(Files.readString(structure.resolve("1-intro/index.md")))
                .describedAs("the components row names no chapter that was not written")
                .contains("| Components | 0 |")
                .doesNotContain("building-block-view");
    }

    /** A system with messages and no components gets chapter 5 for its messages, and no whitebox page. */
    @Test
    void aSystemWithMessagesAndNoComponents_getsChapterFiveWithoutAWhiteboxPage() throws IOException {
        DocumentedSystem publisher = new DocumentedSystem("lonely", "lonely", null, List.of(), null,
                List.of(), List.of(), List.of(new DocumentedMessage("LonelyEvent", "lonely-event",
                MessageKind.EVENT, null, "lonely.event", null, null, null,
                List.of(DocumentedMessageVersion.of("1.0.0")), List.of())));
        GenerationContext publisherContext = new GenerationContext(ArchitectureModel.of(List.of(publisher)),
                "dev", "https://archrepo.example.com/archrepo", MODEL_IMPORTED_AT, GENERATED_AT, LIMITS,
                "/docs/dev/");

        template.writeSystem(Documented.of(publisher), publisherContext,
                content.resolve("systems").resolve("lonely"));

        Path structure = content.resolve("systems/lonely/system-architecture");
        assertThat(structure.resolve("5-building-block-view/events")).exists();
        assertThat(structure.resolve("5-building-block-view/whitebox-view.md")).doesNotExist();
    }

    /**
     * A system that defines no message of a kind gets no group for it: a link into a directory nothing wrote
     * fails the build of every site of the environment, not just this page. Which messages get a page is not
     * decided here - every message the model holds does, because the importer has already refused every name
     * that could not be one.
     * <p>
     * The chapter's own index names no sibling any more - the site's sidebar does, and only for a group that
     * is actually there - so what this still checks is the one thing a dropped group's absence actually
     * guarantees: no folder, no page in it.
     */
    @ParameterizedTest
    @EnumSource(MessageKind.class)
    void aSystemWithoutAMessageKind_getsNeitherTheGroupNorALinkToIt(MessageKind missing) throws IOException {
        // One message of the other kind, so that the chapter is written and only the group is missing.
        MessageKind defined = missing == MessageKind.EVENT ? MessageKind.COMMAND : MessageKind.EVENT;
        DocumentedSystem quiet = new DocumentedSystem("quiet", "quiet", null, List.of(), null,
                List.of(), List.of(),
                List.of(new DocumentedMessage("QuietPing", "quiet-ping", defined,
                        "internal", "quiet-topic", "One message of one kind.", null, null,
                        List.of(DocumentedMessageVersion.of("1.0.0")), List.of())));
        GenerationContext quietContext = new GenerationContext(ArchitectureModel.of(List.of(quiet)),
                "dev", "https://archrepo.example.com/archrepo", MODEL_IMPORTED_AT, GENERATED_AT, LIMITS,
                "/docs/dev/");

        template.writeSystem(Documented.of(quiet), quietContext, content.resolve("systems").resolve("quiet"));

        Path view = content.resolve("systems/quiet/system-architecture/5-building-block-view");
        assertThat(view.resolve(groupOf(missing))).doesNotExist();
        assertThat(view.resolve(groupOf(defined)).resolve("quiet-ping.md")).exists();
    }

    /** The folder of a message kind's group, spelled out rather than derived from the kind's own label. */
    private static String groupOf(MessageKind kind) {
        return switch (kind) {
            case EVENT -> "events";
            case COMMAND -> "commands";
        };
    }

    /** The page is written under the slug the importer handed out, and nothing here derives one. */
    @Test
    void aMessagePageIsWrittenUnderTheSlugTheImporterHandedOut() throws IOException {
        DocumentedSystem named = new DocumentedSystem("named", "named", null, List.of(), null,
                List.of(), List.of(),
                List.of(new DocumentedMessage("NamedThingHappenedEvent", "named-thing-happened", MessageKind.EVENT,
                        "internal", "named-topic", null, null, null, List.of(), List.of())));
        GenerationContext namedContext = new GenerationContext(ArchitectureModel.of(List.of(named)),
                "dev", "https://archrepo.example.com/archrepo", MODEL_IMPORTED_AT, GENERATED_AT, LIMITS,
                "/docs/dev/");

        template.writeSystem(Documented.of(named), namedContext, content.resolve("systems").resolve("named"));

        Path events = content.resolve("systems/named/system-architecture/5-building-block-view/events");
        assertThat(events.resolve("named-thing-happened.md")).exists();
        assertThat(Files.readString(events.resolve("index.md")))
                .contains("/systems/named/system-architecture/building-block-view/events/named-thing-happened/");
    }

    /** The system's root page links a component to the page this tree writes for it. */
    @Test
    void theComponentPageItAnswersForTheRootPageIsTheOneItWrites() throws IOException {
        generate();

        DocumentedComponent component = orders.components().stream()
                .filter(candidate -> candidate.name().equals("orders-intake")).findFirst().orElseThrow();
        assertThat(template.componentPage(orders, component))
                .contains("/systems/" + orders.slug()
                          + "/system-architecture/building-block-view/components/orders-intake/");
        assertThat(read("system-architecture/5-building-block-view/components/orders-intake/index.md"))
                .contains("# orders-intake");
    }

    /** The facts the architecture model holds about a component, on its page in the system's tree. */
    @Test
    void theComponentPage_saysWhatTheComponentIsAndWhereTheModelKnowsItFrom() throws IOException {
        generate();

        assertThat(read("system-architecture/5-building-block-view/components/orders-intake/index.md"))
                .contains("| Type | Backend Service |")
                .contains("| Known from | DEPLOYMENT\\_LOG |");
    }

    /** An event's contracts are named by the roles of an event, as a command's are by those of a command. */
    @Test
    void anEventPage_namesItsContractsByTheRolesOfAnEvent() throws IOException {
        generate();

        assertThat(read("system-architecture/5-building-block-view/events/orders-payment-accepted-event.md"))
                .contains("## Publisher Contracts")
                .doesNotContain("## Sender Contracts");
    }

    /** A component's page asks for the live excerpts of that one component, below its facts. */
    @Test
    void aComponentsPageAsksForItsExcerpts() throws IOException {
        generate();

        String page = read("system-architecture/5-building-block-view/components/orders-intake/index.md");
        assertThat(page).contains("""
                ```jeap-excerpts
                {"page": "component", "system": "%s", "environment": "dev", "components": ["orders-intake"]}
                ```""".formatted(orders.name()));
        assertThat(page.indexOf("```jeap-excerpts")).isGreaterThan(page.indexOf("| Database schema |"))
                .isLessThan(page.indexOf("## Documentation"));
    }

    /**
     * When a component was last seen moves whenever an importer sees it again, so the page asks for it live and
     * carries neither the time nor a warning a later view could contradict: a page that is not generated again
     * would keep both.
     */
    @Test
    void aComponentsPageAsksForWhenItWasLastSeenRatherThanCarryingIt() throws IOException {
        generate();

        String page = read("system-architecture/5-building-block-view/components/orders-intake/index.md");
        assertThat(page).contains("""
                        ```jeap-last-seen
                        {"system": "%s", "environment": "dev", "component": "orders-intake"}
                        ```""".formatted(orders.name()))
                .doesNotContain("Last seen")
                .doesNotContain("Not seen recently")
                .doesNotContain(DisplayTime.of(Instant.parse("2026-01-01T00:00:00Z")));
    }

    /**
     * The site template shows when a page was imported and generated under the page. It reads the display
     * values, so a reader sees {@code 2026-08-28 07:50:00} and not an ISO instant.
     */
    @Test
    void aGeneratedPage_carriesTheTimesAsAReaderReadsThemBesideTheInstants() throws IOException {
        generate();

        assertThat(read("system-architecture/1-intro/index.md"))
                .contains("doc_model_imported_at: \"" + MODEL_IMPORTED_AT + "\"")
                .contains("doc_model_imported_at_display: \"" + DisplayTime.of(MODEL_IMPORTED_AT) + "\"")
                .contains("doc_generated_at: \"" + GENERATED_AT + "\"")
                .contains("doc_generated_at_display: \"" + DisplayTime.of(GENERATED_AT) + "\"");
    }

    /**
     * <b>What jeap-doc-markdown exists for, asserted on a written page.</b>
     * <p>
     * Every description on these pages is free text somebody typed into the architecture repository, and every
     * one of them reaches the page through {@code Md}. The unit tests of that module pin the escaping; nothing
     * pinned that the escaping is actually on the path from the model to a file - a template writing a
     * description into a {@code MarkdownWriter} as a raw string would pass every one of them.
     * <p>
     * The value here opens a Docusaurus admonition, raw HTML, emphasis, a link and a character reference, and
     * it carries a line break: {@code :::} at the start of a line would swallow the rest of the page into an
     * admonition, and a blank line inside a paragraph would start a new block in the middle of one.
     */
    @Test
    void everyDescriptionFromTheModel_reachesThePageEscaped() throws IOException {
        String hostile = ":::danger\nA <script>alert(1)</script> and *stars* & [brackets]";
        String escaped = "\\:::danger A \\<script\\>alert(1)\\</script\\> and \\*stars\\* &amp; \\[brackets\\]";
        orders = withDescriptions(orders, hostile);
        context = new GenerationContext(ArchitectureModel.of(List.of(orders, shipping())), "dev",
                "https://archrepo.example.com/archrepo", MODEL_IMPORTED_AT, GENERATED_AT, LIMITS, "/docs/dev/");

        generate();

        assertThat(read("system-architecture/1-intro/index.md"))
                .describedAs("the system's description")
                .contains(escaped)
                .doesNotContain(hostile);
        assertThat(read("system-architecture/5-building-block-view/components/orders-intake/index.md"))
                .describedAs("a component's description")
                .contains(escaped)
                .doesNotContain(hostile);
        assertThat(read("system-architecture/5-building-block-view/events/orders-payment-accepted-event.md"))
                .describedAs("a message's description")
                .contains(escaped)
                .doesNotContain(hostile);
        // The front matter carries the value as it came, and that is right: it is YAML rather than Markdown,
        // and the writer quotes it there. What may not happen is a line of the body starting with the
        // directive, which is what would swallow the rest of the page into an admonition.
        assertThat(everyPageBut())
                .describedAs("and no page of the tree has a line of its body opening an admonition of its own")
                .allSatisfy(page -> assertThat(bodyOf(page)).doesNotContainPattern("(?m)^:::danger"));
    }

    /** The page without its front matter, which is YAML: it quotes what it carries rather than escaping it. */
    private static String bodyOf(String page) {
        return page.replaceFirst("(?s)^---\n.*?\n---\n", "");
    }

    /** The same system, with the given text as the description of it, of every component and of every message. */
    private static DocumentedSystem withDescriptions(DocumentedSystem system, String description) {
        return new DocumentedSystem(system.name(), system.slug(), description, system.aliases(), system.team(),
                system.components().stream()
                        .map(component -> new DocumentedComponent(component.name(), component.slug(),
                                description, component.type(), component.team(), component.importer(),
                                component.lastSeen(), component.restApis(), component.openApi(),
                                component.databaseSchema(), null))
                        .toList(),
                system.relations(),
                system.messages().stream()
                        .map(message -> new DocumentedMessage(message.name(), message.slug(), message.kind(),
                                message.scope(), message.topic(), description, message.descriptorUrl(),
                                message.documentationUrl(), message.versions(), message.contracts()))
                        .toList());
    }

    private static DocumentedMessageVersion replicated(String version) {
        return new DocumentedMessageVersion(version, "BACKWARD", "0.9.0",
                new MessageSchema("Key" + version + ".avdl", "https://registry/Key" + version + ".avdl",
                        "string orderId; // key of " + version),
                new MessageSchema("Value" + version + ".avdl", "https://registry/Value" + version + ".avdl",
                        "string orderId;\nint total; // value of " + version));
    }

    private String read(String relative) throws IOException {
        return Files.readString(systemDirectory.resolve(relative), StandardCharsets.UTF_8);
    }

    private List<String> everyPageBut(String... excluded) throws IOException {
        List<String> excludedPaths = List.of(excluded);
        try (Stream<Path> files = Files.walk(systemDirectory)) {
            return files.filter(Files::isRegularFile)
                    .filter(file -> file.toString().endsWith(".md"))
                    .filter(file -> !excludedPaths.contains(
                            systemDirectory.relativize(file).toString().replace('\\', '/')))
                    .map(file -> {
                        try {
                            return Files.readString(file, StandardCharsets.UTF_8);
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    })
                    .toList();
        }
    }

    /**
     * Every component of the system carries its own structure, and the component's page links to it. The link
     * is written after the subtree and only because it exists - one to a page nothing wrote fails the build of
     * every site of the environment.
     */
    @Test
    void everyComponentCarriesItsOwnStructureAndItsPageLinksToIt() throws IOException {
        generate();

        for (String component : List.of("orders-intake", "orders-risk")) {
            String structure = "5-building-block-view/components/" + component + "/component-architecture/";
            assertThat(systemDirectory.resolve("system-architecture/" + structure + "index.md"))
                    .describedAs("the structure below %s", component).isRegularFile();
            assertThat(read("system-architecture/5-building-block-view/components/" + component + "/index.md"))
                    .describedAs("the page of %s links to it", component)
                    .contains("## Documentation")
                    .contains("/systems/orders/system-architecture/building-block-view/components/"
                              + component + "/component-architecture/");
        }
    }

    /** The system's own tree, without what the components hang below their pages. */
    private List<String> filesOfTheSystemsOwnTree() throws IOException {
        return filesUnder(systemDirectory).stream()
                .filter(file -> !file.contains("/component-architecture/"))
                .toList();
    }

    private List<String> filesUnder(Path directory) throws IOException {
        try (Stream<Path> files = Files.walk(directory)) {
            return files.filter(Files::isRegularFile)
                    .map(file -> directory.relativize(file).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        }
    }

    private static DocumentedSystem orders() {
        DocumentedComponent intake = new DocumentedComponent("orders-intake", "orders-intake",
                "Takes payments in", ComponentType.BACKEND_SERVICE, new Team("Team Blue", "blue@example.com", null, null),
                "DEPLOYMENT_LOG", ZonedDateTime.parse("2026-01-01T00:00:00Z"), List.of(), null, null, null);
        // A second component, and a relation between the two: the whitebox page draws the decomposition on
        // its own as well as with the systems around it, and one component cannot show that.
        DocumentedComponent risk = new DocumentedComponent("orders-risk", "orders-risk", "Scores an order",
                ComponentType.BACKEND_SERVICE, new Team("Team Blue", "blue@example.com", null, null),
                "DEPLOYMENT_LOG", ZonedDateTime.parse("2026-08-27T04:00:00Z"), List.of(), null, null, null);
        SystemRelation event = new SystemRelation(RelationKind.EVENT, "shipping", "shipping-gateway", "orders",
                "orders-intake", "OrdersPaymentAcceptedEvent", null, null, null);
        SystemRelation internal = new SystemRelation(RelationKind.EVENT, "orders", "orders-risk", "orders",
                "orders-intake", "OrdersPaymentAcceptedEvent", null, null, null);
        return new DocumentedSystem("orders", "orders", "Takes orders and follows them through", List.of("ORDERS", "order-desk", "Order-Desk"),
                new Team("Team Blue", "blue@example.com", "https://jira/orders", "https://confluence/orders"),
                List.of(intake, risk), List.of(event, internal),
                List.of(
                        new DocumentedMessage("OrdersPaymentAcceptedEvent", "orders-payment-accepted-event",
                                MessageKind.EVENT, "internal",
                                "orders-payment", "The payment was accepted.", "https://descriptor/1",
                                null, List.of(DocumentedMessageVersion.of("1.0.0")),
                                List.of(new MessageContract(ContractRole.PRODUCES, "orders-intake", "orders",
                                        "orders-payment", List.of("1.0.0")))),
                        new DocumentedMessage("OrdersCheckErpAvailabilityV2Command",
                                "orders-check-erp-availability-v2-command", MessageKind.COMMAND,
                                "internal", "orders-erp-command", "Checks whether an order can be filled.",
                                "https://descriptor/2", null, List.of(DocumentedMessageVersion.of("1.0.0"), DocumentedMessageVersion.of("2.0.0")),
                                List.of(new MessageContract(ContractRole.PRODUCES, "orders-intake", "orders",
                                                "orders-erp-command", List.of("2.0.0")),
                                        new MessageContract(ContractRole.CONSUMES, "shipping-gateway", "shipping",
                                                "orders-erp-command", List.of("1.0.0")),
                                        new MessageContract(ContractRole.UNKNOWN, "orders-audit", "orders",
                                                "orders-erp-command", List.of("1.0.0"))))));
    }

    /**
     * The neighbour, which defines a message of its own that a component of {@code orders} consumes. A
     * relation belongs to the system that defines it, so an inbound edge of {@code orders} is declared here.
     */
    private static DocumentedSystem shipping() {
        return new DocumentedSystem("shipping", "shipping", "Sends the goods out", List.of(), null,
                List.of(new DocumentedComponent("shipping-gateway", "shipping-gateway", null,
                        ComponentType.BACKEND_SERVICE, null, null, null, List.of(), null, null, null)),
                List.of(new SystemRelation(RelationKind.EVENT, "orders", "orders-intake", "shipping",
                        "shipping-gateway", "ShippingArrangedEvent", null, null, null)),
                List.of());
    }

    /**
     * <b>The anti-drift test.</b> Everything a template writes into a chapter is a name an upload may not
     * reuse, and {@code generatedNames} is where that is declared. This walks the tree the generator actually
     * wrote and fails if a file appears in a chapter that nothing reserves.
     * <p>
     * It is the only thing that keeps the reserved names true a year from now: a page added to a chapter
     * without being declared fails here, in the module that added it, rather than as a duplicate route in a
     * site build twenty minutes after somebody uploaded a page of the same name.
     * <p>
     * The chapter's own level and no deeper - that is the level an uploaded page lies at. An asset may lie
     * deeper, and an asset occupies no name.
     */
    @Test
    void everyFileWrittenIntoAChapterIsAReservedName() throws IOException {
        context = context.withReactions(reactionsOfOrders());

        generate();

        Path structure = systemDirectory.resolve("system-architecture");
        assertThat(structure).isDirectory();
        int chaptersChecked = 0;
        try (Stream<Path> chapters = Files.list(structure)) {
            for (Path chapter : chapters.filter(Files::isDirectory).toList()) {
                chaptersChecked++;
                assertChapterHoldsOnlyReservedNames(chapter, SubjectKind.SYSTEM);
            }
        }
        assertThat(chaptersChecked).describedAs("the chapters this template generates into").isEqualTo(4);
    }

    /**
     * Every entry at a chapter's own level is either what the domain reserves for every template, or a name
     * the template declares it generates for this kind of subject.
     */
    private void assertChapterHoldsOnlyReservedNames(Path chapter, SubjectKind subject) throws IOException {
        StructureChapter declared = template.chapterOfFolder(chapter.getFileName().toString()).orElseThrow(
                () -> new AssertionError("The generator wrote a folder that is no chapter of the template: "
                                         + chapter.getFileName()));
        Set<String> generated = template.generatedNames(declared, subject);
        try (Stream<Path> entries = Files.list(chapter)) {
            for (Path entry : entries.toList()) {
                String name = entry.getFileName().toString();
                if (CategoryFile.NAME.equals(name) || "index.md".equals(name)) {
                    continue;
                }
                String withoutExtension = name.endsWith(".md") ? name.substring(0, name.length() - 3) : name;
                assertThat(generated)
                        .describedAs("%s/%s is written by the generator and has to be declared in "
                                     + "Arc42Template.generatedNames(%s, %s), or an upload carrying a page of "
                                     + "that name would be accepted and then fail the build of this part",
                                chapter.getFileName(), name, declared.folder(), subject)
                        .contains(withoutExtension);
            }
        }
    }
}
