package ch.admin.bit.jeap.doc.template.arc42;

import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem;
import ch.admin.bit.jeap.doc.domain.custom.CustomSubject;
import ch.admin.bit.jeap.doc.domain.template.DiagramLimits;
import ch.admin.bit.jeap.doc.domain.template.GenerationContext;
import ch.admin.bit.jeap.doc.domain.template.StructureChapter;
import ch.admin.bit.jeap.doc.domain.template.SystemDocumentation;
import ch.admin.bit.jeap.doc.domain.upload.SubjectKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * The twelve chapters, their folder names and their order.
 * <p>
 * It reads as a restatement of the class it tests, and that is the point: these names are what an upload's
 * archive carries, what the structural validation will check and what the generator writes, so changing one is
 * a change to a contract with every repository that publishes documentation. This is where that change has to
 * be deliberate.
 */
class Arc42TemplateTest {

    private final Arc42Template template = new Arc42Template();

    @Test
    void theTwelveChaptersOfArc42_inOrder() {
        assertThat(template.chapters()).extracting(StructureChapter::number, StructureChapter::folder,
                        StructureChapter::urlSegment, StructureChapter::label)
                .containsExactly(
                        tuple(1, "1-intro", "intro", "1. Introduction and Goals"),
                        tuple(2, "2-constraints", "constraints", "2. Architecture Constraints"),
                        tuple(3, "3-context-and-scope", "context-and-scope", "3. Context and Scope"),
                        tuple(4, "4-solution-strategy", "solution-strategy", "4. Solution Strategy"),
                        tuple(5, "5-building-block-view", "building-block-view", "5. Building Block View"),
                        tuple(6, "6-runtime-view", "runtime-view", "6. Runtime View"),
                        tuple(7, "7-deployment-view", "deployment-view", "7. Deployment View"),
                        tuple(8, "8-crosscutting-concepts", "crosscutting-concepts",
                                "8. Cross-cutting Concepts"),
                        tuple(9, "9-architecture-decision-records", "architecture-decision-records",
                                "9. Architecture Decisions"),
                        tuple(10, "10-quality-requirements", "quality-requirements", "10. Quality Requirements"),
                        tuple(11, "11-risks", "risks", "11. Risks and Technical Debt"),
                        tuple(12, "12-glossary", "glossary", "12. Glossary"));
    }

    /**
     * A template is named for the thing it describes: the same structure reads as <i>System Architecture</i>
     * under a system and as <i>Component Architecture</i> under a component, because repeating the system
     * wording inside a component would read as if the component documented the system.
     */
    @Test
    void theTemplateIsNamedForWhatItDescribes() {
        assertThat(template.id()).isEqualTo("arc42");
        assertThat(template.systemPathSegment()).isEqualTo("system-architecture");
        assertThat(template.systemLabel()).isEqualTo("System Architecture");
        assertThat(template.componentPathSegment()).isEqualTo("component-architecture");
        assertThat(template.componentLabel()).isEqualTo("Component Architecture");
    }

    @Test
    void aFolderResolvesToItsChapter_andAnUnknownOneToNothing() {
        assertThat(template.chapterOfFolder("5-building-block-view"))
                .contains(Arc42Chapters.BUILDING_BLOCK_VIEW);
        assertThat(template.chapterOfFolder("9-adr")).describedAs("the old spelling").isEmpty();
        assertThat(template.chapterOfFolder("13-appendix")).isEmpty();
    }

    /**
     * Only the four chapters with something to generate are created; the other eight are absent, and the gap in
     * the numbering is what tells a reader that they have not been written.
     */
    @Test
    void onlyTheChaptersWithSomethingInThemAreGenerated() {
        assertThat(Arc42Template.GENERATED_CHAPTERS).containsExactly(
                Arc42Chapters.INTRODUCTION, Arc42Chapters.CONTEXT_AND_SCOPE,
                Arc42Chapters.BUILDING_BLOCK_VIEW, Arc42Chapters.RUNTIME_VIEW);
    }

    @Test
    void everyChapterSaysWhatItAnswers() {
        assertThat(template.chapters()).allSatisfy(chapter ->
                assertThat(Arc42Chapters.summaryOf(chapter)).isNotBlank());
    }

    private static org.assertj.core.groups.Tuple tuple(Object... values) {
        return org.assertj.core.groups.Tuple.tuple(values);
    }

    @Test
    void theChaptersAreTwelveAndNumberedOneToTwelve() {
        assertThat(template.chapters()).hasSize(12);
        assertThat(template.chapters()).extracting(StructureChapter::number)
                .isEqualTo(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12));
    }

    /**
     * The extensions an upload may carry: Markdown, the image formats, and the files a page links to.
     */
    @Test
    void allowedFileExtensions_areMarkdownTheImageFormatsAndLinkedFiles() {
        assertThat(template.allowedFileExtensions()).containsExactlyInAnyOrder(
                "md",
                "png", "jpg", "jpeg", "gif", "webp", "avif", "svg",
                "pdf", "txt", "csv", "json", "yaml", "yml");
    }

    /**
     * <b>{@code mdx} is not on the list and must not be.</b> MDX is a programming language, and documentation
     * the doc service did not write itself is not trusted with one - decision 10.
     */
    @Test
    void allowedFileExtensions_doNotIncludeMdx() {
        // json is allowed: _category_.json and _category_.yml are refused for their underscore, not their type.
        assertThat(template.allowedFileExtensions()).doesNotContain("mdx", "html", "js");
    }

    /** What the template writes for a system, chapter by chapter - the names an upload may not reuse. */
    @Test
    void generatedNames_forASystem_areThePagesAndGroupsItWrites() {
        assertThat(template.generatedNames(Arc42Chapters.CONTEXT_AND_SCOPE, SubjectKind.SYSTEM))
                .containsExactly("system-context-view");
        assertThat(template.generatedNames(Arc42Chapters.BUILDING_BLOCK_VIEW, SubjectKind.SYSTEM))
                .describedAs("the whitebox view, and the three folders beside it - a group and a page of one "
                             + "name are one URL")
                .containsExactlyInAnyOrder("whitebox-view", "components", "libraries", "events", "commands");
        assertThat(template.generatedNames(Arc42Chapters.RUNTIME_VIEW, SubjectKind.SYSTEM))
                .containsExactly("system-reactions");
    }

    @Test
    void generatedNames_forAComponent_areItsOwnPages() {
        assertThat(template.generatedNames(Arc42Chapters.CONTEXT_AND_SCOPE, SubjectKind.COMPONENT))
                .containsExactly("context-view");
        assertThat(template.generatedNames(Arc42Chapters.BUILDING_BLOCK_VIEW, SubjectKind.COMPONENT))
                .containsExactlyInAnyOrder("database-schema", "rest-api", "messages");
        assertThat(template.generatedNames(Arc42Chapters.RUNTIME_VIEW, SubjectKind.COMPONENT))
                .containsExactly("component-reactions");
    }

    /**
     * <b>One page is generated for a library</b>, from what its upload said about it. No architecture model
     * holds a library, so every other chapter of one is the team's to write.
     */
    @Test
    void generatedNames_forALibrary_areTheOnePageWrittenFromItsUpload() {
        assertThat(template.generatedNames(Arc42Chapters.INTRODUCTION, SubjectKind.LIBRARY))
                .containsExactly("library-overview");
        for (StructureChapter chapter : Arc42Chapters.ALL) {
            if (chapter.equals(Arc42Chapters.INTRODUCTION)) {
                continue;
            }
            assertThat(template.generatedNames(chapter, SubjectKind.LIBRARY))
                    .describedAs("nothing else is generated for a library, in %s", chapter.folder())
                    .isEmpty();
        }
    }

    /**
     * The page a subject gets when the architecture model does not hold it, reserved <b>whether or not</b>
     * the model holds it. This is a declaration read by the upload validation, which knows nothing about a
     * landscape - reserved only while the model is silent, one and the same upload would be valid on one day
     * and refused on the next, decided by an import.
     */
    @Test
    void generatedNames_reserveTheUnknownSubjectPage_forASystemAndAComponent() {
        assertThat(template.generatedNames(Arc42Chapters.INTRODUCTION, SubjectKind.SYSTEM))
                .contains("not-in-the-architecture-model");
        assertThat(template.generatedNames(Arc42Chapters.INTRODUCTION, SubjectKind.COMPONENT))
                .contains("not-in-the-architecture-model");
    }

    static Stream<Arguments> subjectsDocumentedOnlyByAMicrosite() {
        String buildingBlocks = Arc42Template.SYSTEM_SEGMENT + "/5-building-block-view/";
        return Stream.of(
                arguments(SubjectKind.SYSTEM, "atlas", null, Arc42Template.SYSTEM_SEGMENT),
                arguments(SubjectKind.COMPONENT, "orders", "orders-reports",
                        buildingBlocks + "components/orders-reports/" + Arc42Template.COMPONENT_SEGMENT),
                arguments(SubjectKind.LIBRARY, "orders", "orders-client",
                        buildingBlocks + "libraries/orders-client/" + Arc42Template.LIBRARY_SEGMENT));
    }

    /**
     * <b>A subject whose only documentation is a microsite is still a subject.</b> A system the model does not
     * hold, a component it does not hold and a library have no page row then, so nothing but the microsite
     * says that they and their chapter exist - and the framing page is the only way a reader reaches it.
     */
    @ParameterizedTest
    @MethodSource("subjectsDocumentedOnlyByAMicrosite")
    void aSubjectDocumentedOnlyByAMicrosite_getsItsTreeAndFramingPage(SubjectKind kind, String system, String name,
                                                                      String tree, @TempDir Path content)
            throws IOException {
        DocumentedSystem orders = new DocumentedSystem("ORDERS", "orders", "Takes orders", List.of(), null,
                List.of(), List.of(), List.of());
        Optional<DocumentedSystem> model = kind == SubjectKind.SYSTEM ? Optional.empty() : Optional.of(orders);
        SystemDocumentation documented = Documented.onlyByAMicrosite(model,
                new CustomSubject(Documented.SITE, kind, system, name), "8-crosscutting-concepts", "reference");
        Instant now = Instant.parse("2026-09-11T09:00:00Z");
        GenerationContext context = new GenerationContext(new ArchitectureModel(model.stream().toList()), "prod",
                "https://archrepo.example", now, now, new DiagramLimits(100, 4, 40, 100, 200, 40, 20, 1000), "/");
        Path systemDirectory = content.resolve("systems").resolve(system);

        template.writeSystem(documented, context, systemDirectory);

        Path structure = systemDirectory.resolve(tree);
        Path chapter = structure.resolve("8-crosscutting-concepts");
        assertThat(Files.readString(structure.resolve("index.md")))
                .describedAs("the subject's landing page lists the chapter only the microsite names")
                .contains("Cross-cutting Concepts");
        assertThat(chapter.resolve("_category_.json")).exists();
        assertThat(chapter.resolve("index.md")).describedAs("the chapter has a landing page").exists();
        assertThat(chapter.resolve("reference-microsite.md"))
                .describedAs("and the page framing the microsite is written into it").exists();
    }

    /** A chapter this template writes nothing into occupies no name in it. */
    @Test
    void generatedNames_forAChapterNothingIsWrittenInto_areNone() {
        assertThat(template.generatedNames(Arc42Chapters.GLOSSARY, SubjectKind.SYSTEM)).isEmpty();
        assertThat(template.generatedNames(Arc42Chapters.RISKS, SubjectKind.COMPONENT)).isEmpty();
        assertThat(template.generatedNames(null, SubjectKind.SYSTEM)).isEmpty();
        assertThat(template.generatedNames(Arc42Chapters.INTRODUCTION, null)).isEmpty();
    }
}
