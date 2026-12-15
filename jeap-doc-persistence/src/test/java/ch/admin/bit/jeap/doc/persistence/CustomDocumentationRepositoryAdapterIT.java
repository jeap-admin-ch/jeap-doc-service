package ch.admin.bit.jeap.doc.persistence;

import ch.admin.bit.jeap.doc.domain.custom.CustomDocumentation;
import ch.admin.bit.jeap.doc.domain.custom.CustomPage;
import ch.admin.bit.jeap.doc.domain.custom.CustomProvenance;
import ch.admin.bit.jeap.doc.domain.custom.CustomSet;
import ch.admin.bit.jeap.doc.domain.custom.CustomSetKey;
import ch.admin.bit.jeap.doc.domain.custom.CustomSubject;
import ch.admin.bit.jeap.doc.domain.custom.OrderHint;
import ch.admin.bit.jeap.doc.domain.custom.SubjectDeployment;
import ch.admin.bit.jeap.doc.domain.port.CustomDocumentationRepository;
import ch.admin.bit.jeap.doc.domain.upload.SourceFormat;
import ch.admin.bit.jeap.doc.domain.upload.SubjectKind;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static ch.admin.bit.jeap.doc.domain.custom.SubjectDeployment.State.DEPLOYED;
import static ch.admin.bit.jeap.doc.domain.custom.SubjectDeployment.State.AWAITING_DEPLOYMENT;
import static ch.admin.bit.jeap.doc.domain.custom.SubjectDeployment.State.UNDEPLOYED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class CustomDocumentationRepositoryAdapterIT extends PostgresTestContainerBase {

    private static final Instant NOW = Instant.parse("2026-09-11T07:30:00Z");
    private static final String SHA256 = "6b86b273ff34fce19d6b804eff5a3f5747ada4eaa22f1d49c01e52ddb7875b4b";

    @Autowired
    private CustomDocumentationRepository documentation;

    /** A site of its own per test, so the classes and the tests of this module do not read each other's sets. */
    private final String site = "site-" + UUID.randomUUID();

    private CustomSetKey systemKey() {
        return new CustomSetKey(site, SubjectKind.SYSTEM, "orders", null, SourceFormat.MARKDOWN, "arc42",
                null, null);
    }

    private CustomSetKey componentKey(String component) {
        return new CustomSetKey(site, SubjectKind.COMPONENT, "orders", component, SourceFormat.MARKDOWN,
                "arc42", null, null);
    }

    private static CustomSet setOf(CustomSetKey key, long revision, CustomPage... pages) {
        return new CustomSet(null, key, null, revision, "current/docs/" + revision + "/bundle.zip", SHA256,
                4096,
                new CustomProvenance("orders-docs", "main", "cafebabe", NOW, "1.2.3", NOW), List.of(pages));
    }

    private static CustomPage page(String chapter, String fileName, String title, int position) {
        return new CustomPage(chapter, fileName, title, position, false);
    }

    private static CustomPage page(String chapter, String fileName, String title, int position,
                                    OrderHint hint) {
        return new CustomPage(chapter, fileName, title, position, false, hint);
    }

    /** An HTML set, whose identity carries where it is embedded and whose label names it in the menu. */
    private CustomSetKey micrositeKey() {
        return new CustomSetKey(site, SubjectKind.COMPONENT, "orders", "orders-intake", SourceFormat.HTML,
                "arc42", "8-crosscutting-concepts", "configuration-reference");
    }

    private static CustomSet micrositeOf(CustomSetKey key, long revision, String label) {
        return micrositeOf(key, revision, label, OrderHint.NONE);
    }

    private static CustomSet micrositeOf(CustomSetKey key, long revision, String label, OrderHint hint) {
        return new CustomSet(null, key, label, revision, "current/docs/" + revision + "/bundle.zip", SHA256,
                4096,
                new CustomProvenance("orders-docs", "main", "cafebabe", NOW, "1.2.3", NOW), List.of(), hint);
    }

    /**
     * What a set carries beside its key and its files, through the real columns. The label is the one thing a
     * microsite carries that neither its key nor its files hold: an HTML set has no pages to take a title from.
     * <b>A microsite's placement lives on the set, not on a page</b>, so the upload parameters of the same three
     * names are read onto the row {@link ch.admin.bit.jeap.doc.domain.custom.Microsite#of} builds its hint from.
     * Markdown has no label: every page of such a set carries its own title and its own placement.
     */
    @Test
    void replace_thenLabelsAndPlacementsRoundTrip() {
        CustomSetKey microsite = micrositeKey();
        OrderHint setHint = new OrderHint(null, OrderHint.Direction.AFTER, "database-schema");
        CustomSetKey markdown = systemKey();
        OrderHint pageHint = new OrderHint(2.5, OrderHint.Direction.BEFORE, "system-context-view");

        documentation.replace(micrositeOf(microsite, 1, "Configuration Reference", setHint));
        documentation.replace(setOf(markdown, 2,
                page("3-context-and-scope", "systemuebersicht.md", "Systemübersicht", 1, pageHint),
                page("1-intro", "why.md", "Why", 1)));

        CustomSet storedMicrosite = documentation.find(microsite).orElseThrow();
        assertThat(storedMicrosite.label()).isEqualTo("Configuration Reference");
        assertThat(storedMicrosite.hint()).isEqualTo(setHint);
        CustomSet storedMarkdown = documentation.find(markdown).orElseThrow();
        assertThat(storedMarkdown.label()).isNull();
        assertThat(storedMarkdown.pages()).extracting(CustomPage::fileName, CustomPage::hint)
                .containsExactlyInAnyOrder(tuple("systemuebersicht.md", pageHint), tuple("why.md", OrderHint.NONE));
    }

    /** A team may rename its microsite, and what the menu shows is what the last upload called it. */
    @Test
    void replace_whenTheMicrositeIsUploadedAgainUnderAnotherLabel_thenTheStoredLabelIsTheNewOne() {
        CustomSetKey key = micrositeKey();
        documentation.replace(micrositeOf(key, 1, "Configuration Reference"));

        documentation.replace(micrositeOf(key, 2, "Configuration"));

        assertThat(documentation.find(key).orElseThrow().label()).isEqualTo("Configuration");
    }

    @Test
    void replace_whenTheSetIsNew_thenStoredWithItsPages() {
        CustomDocumentationRepository.Replaced replaced = documentation.replace(setOf(systemKey(), 1,
                page("1-intro", "goals.md", "Goals", 1),
                page("2-constraints", "given.md", "What was given", 1),
                new CustomPage("2-constraints", "sketch.png", null, 0, true)));

        CustomSet stored = replaced.set();
        assertThat(replaced.previousObjectKey()).describedAs("a new set replaced nothing").isEmpty();
        assertThat(stored.id()).isNotNull();
        assertThat(stored.key()).isEqualTo(systemKey());
        assertThat(stored.pages()).hasSize(3);
        assertThat(documentation.find(systemKey())).isPresent();
        assertThat(documentation.find(systemKey()).orElseThrow().provenance().version()).isEqualTo("1.2.3");
    }

    @Test
    void replace_whenTheSetIsSmaller_thenWhatIsGoneIsGone() {
        documentation.replace(setOf(systemKey(), 1,
                page("1-intro", "goals.md", "Goals", 1),
                page("12-glossary", "terms.md", "Terms", 1)));

        CustomDocumentationRepository.Replaced result = documentation.replace(setOf(systemKey(), 2,
                page("1-intro", "goals.md", "Goals", 1)));

        CustomSet replaced = result.set();
        assertThat(result.previousObjectKey())
                .describedAs("the object the set stopped naming, which only this call can still name")
                .contains("current/docs/1/bundle.zip");
        assertThat(replaced.pages()).extracting(CustomPage::path).containsExactly("1-intro/goals.md");
        assertThat(replaced.revision()).isEqualTo(2);
        assertThat(replaced.objectKey()).describedAs("a replaced set is a new object").contains("/2/");
        CustomSet read = documentation.find(systemKey()).orElseThrow();
        assertThat(read.id()).describedAs("the same set, replaced rather than added").isEqualTo(replaced.id());
        assertThat(read.pages()).hasSize(1);
    }

    @Test
    void replace_whenOnlyTheTemplateDiffers_thenBothSetsStand() {
        CustomSetKey other = new CustomSetKey(site, SubjectKind.SYSTEM, "orders", null,
                SourceFormat.MARKDOWN, "something-else", null, null);

        documentation.replace(setOf(systemKey(), 1, page("1-intro", "goals.md", "Goals", 1)));
        documentation.replace(setOf(other, 2, page("1-intro", "goals.md", "Goals", 1)));

        assertThat(documentation.find(systemKey())).isPresent();
        assertThat(documentation.find(other)).isPresent();
        assertThat(documentation.of(site, "orders").sets())
                .describedAs("a template switch leaves the old set behind, which is why removal is a call")
                .hasSize(2);
    }

    @Test
    void theKey_comparesAMissingNameAsAnEmptyOne() {
        documentation.replace(setOf(systemKey(), 1, page("1-intro", "goals.md", "Goals", 1)));
        documentation.replace(setOf(componentKey("orders-intake"), 2, page("1-intro", "why.md", "Why", 1)));

        assertThat(documentation.find(systemKey())).describedAs("two null names would not conflict in "
                                                               + "PostgreSQL, so the index folds them")
                .isPresent();
        assertThat(documentation.find(componentKey("orders-intake"))).isPresent();
        assertThat(documentation.find(componentKey("orders-dispatch"))).isEmpty();
    }

    @Test
    void of_readsEverythingDocumentedForOneSystem() {
        documentation.replace(setOf(systemKey(), 1, page("1-intro", "goals.md", "Goals", 1)));
        documentation.replace(setOf(componentKey("orders-intake"), 2, page("1-intro", "why.md", "Why", 1)));
        documentation.replace(setOf(new CustomSetKey(site, SubjectKind.LIBRARY, "orders", "orders-client",
                SourceFormat.MARKDOWN, "arc42", null, null), 3, page("1-intro", "use.md", "Use", 1)));

        CustomDocumentation read = documentation.of(site, "orders");

        assertThat(read.documentsTheSystem()).isTrue();
        assertThat(read.documentedComponents()).extracting(CustomSubject::name).containsExactly("orders-intake");
        assertThat(read.libraries()).extracting(CustomSubject::name).containsExactly("orders-client");
        assertThat(read.chapterFoldersOf(componentKey("orders-intake").subject())).containsExactly("1-intro");
        assertThat(documentation.of(site, "shipping").isEmpty())
                .describedAs("another system of the site has nothing documented").isTrue();
    }

    @Test
    void subjectsOf_isEachSubjectOnce_whateverItsSets() {
        documentation.replace(setOf(systemKey(), 1, page("1-intro", "goals.md", "Goals", 1)));
        documentation.replace(setOf(new CustomSetKey(site, SubjectKind.SYSTEM, "orders", null,
                SourceFormat.MARKDOWN, "something-else", null, null), 2,
                page("1-intro", "goals.md", "Goals", 1)));
        documentation.replace(setOf(componentKey("orders-intake"), 3, page("1-intro", "why.md", "Why", 1)));

        assertThat(documentation.subjectsOf(site))
                .describedAs("a subject with two templates is one subject")
                .containsExactly(systemKey().subject(), componentKey("orders-intake").subject());
    }

    /**
     * <b>Two uploads of one set at once.</b> Replacing a set is a row and then its pages: reading the row and
     * writing it separately let both transactions delete the pages of the set and both insert their own, and
     * the set ended up carrying the pages of two uploads under one revision - or, where the two named one
     * file, failing at commit. The row is written in one statement now, which takes its lock, so the second
     * upload waits there and its delete then sees what the first one wrote.
     */
    @Test
    void replace_whenTwoUploadsOfOneSetRunAtOnce_thenTheSetCarriesOneOfThemWhole() throws Exception {
        documentation.replace(setOf(systemKey(), 1, page("1-intro", "goals.md", "Goals", 1)));
        CustomSet first = setOf(systemKey(), 2,
                page("1-intro", "goals.md", "Goals", 1),
                page("2-constraints", "given.md", "What was given", 2));
        CustomSet second = setOf(systemKey(), 3,
                page("1-intro", "goals.md", "Goals", 1),
                page("12-glossary", "terms.md", "Terms", 2));

        CyclicBarrier bothReady = new CyclicBarrier(2);
        ExecutorService uploads = Executors.newFixedThreadPool(2);
        try {
            List<Future<CustomDocumentationRepository.Replaced>> written = uploads.invokeAll(List.of(
                    replacing(first, bothReady), replacing(second, bothReady)));
            for (Future<CustomDocumentationRepository.Replaced> outcome : written) {
                outcome.get(30, TimeUnit.SECONDS);
            }
        } finally {
            uploads.shutdownNow();
        }

        CustomSet read = documentation.find(systemKey()).orElseThrow();
        assertThat(read.revision()).isIn(2L, 3L);
        assertThat(read.pages()).extracting(CustomPage::path)
                .describedAs("the pages of one upload, and not a mixture of the two")
                .containsExactlyInAnyOrderElementsOf(
                        (read.revision() == 2 ? first : second).pages().stream()
                                .map(CustomPage::path).toList());
        assertThat(documentation.of(site, "orders").sets())
                .describedAs("one set, replaced twice")
                .hasSize(1);
    }

    private Callable<CustomDocumentationRepository.Replaced> replacing(CustomSet set, CyclicBarrier ready) {
        return () -> {
            ready.await(30, TimeUnit.SECONDS);
            return documentation.replace(set);
        };
    }

    /**
     * A projection, because it is asked while a request is served: the site partition adds these subjects to
     * the systems of the architecture model. What is read back has to be the subjects and nothing else.
     */
    @Test
    void subjectsOf_isTheSubjectsOfThatSiteAndOfNoOther() {
        documentation.replace(setOf(systemKey(), 1, page("1-intro", "goals.md", "Goals", 1)));
        documentation.replace(setOf(componentKey("orders-intake"), 2, page("1-intro", "why.md", "Why", 1)));
        documentation.replace(setOf(new CustomSetKey("another-" + site, SubjectKind.SYSTEM, "shipping", null,
                SourceFormat.MARKDOWN, "arc42", null, null), 3, page("1-intro", "goals.md", "Goals", 1)));

        assertThat(documentation.subjectsOf(site))
                .describedAs("the system before its components, which a database sorting a null would not do")
                .containsExactly(systemKey().subject(), componentKey("orders-intake").subject());
    }

    /**
     * A subject documented only by a microsite has no page rows, and it is a subject all the same: the site
     * partition gives it a part, and the build reads its set to write its tree.
     */
    @Test
    void subjectsOf_whenASubjectHasOnlyAMicrosite_thenItIsOneOfThem() {
        CustomSetKey atlas = new CustomSetKey(site, SubjectKind.SYSTEM, "atlas", null, SourceFormat.HTML,
                "arc42", "8-crosscutting-concepts", "reference");
        documentation.replace(micrositeOf(atlas, 1, "Reference"));
        documentation.replace(micrositeOf(micrositeKey(), 2, "Configuration Reference"));

        assertThat(documentation.subjectsOf(site))
                .containsExactlyInAnyOrder(atlas.subject(), micrositeKey().subject());
        assertThat(documentation.of(site, "atlas").sets()).extracting(CustomSet::key).containsExactly(atlas);
    }

    /** A build of one landscape has to generate the same site twice, whatever the heap order happens to be. */
    @Test
    void of_thenTheSetsComeBackInAStableOrder() {
        documentation.replace(setOf(componentKey("orders-intake"), 1, page("1-intro", "why.md", "Why", 1)));
        documentation.replace(setOf(systemKey(), 2, page("1-intro", "goals.md", "Goals", 1)));
        documentation.replace(setOf(componentKey("orders-dispatch"), 3, page("1-intro", "why.md", "Why", 1)));
        // Replaced, which is what used to move a row to the end of the heap.
        documentation.replace(setOf(componentKey("orders-intake"), 4, page("1-intro", "why.md", "Why", 1)));

        List<Long> first = documentation.of(site, "orders").sets().stream().map(CustomSet::id).toList();

        assertThat(documentation.of(site, "orders").sets().stream().map(CustomSet::id)).isEqualTo(first);
    }

    @Test
    void remove_takesTheSetAndItsPages() {
        CustomSetKey otherTemplate = new CustomSetKey(site, SubjectKind.SYSTEM, "orders", null,
                SourceFormat.MARKDOWN, "something-else", null, null);
        documentation.replace(setOf(systemKey(), 1, page("1-intro", "goals.md", "Goals", 1)));
        documentation.replace(setOf(otherTemplate, 2, page("1-intro", "goals.md", "Goals", 1)));

        assertThat(documentation.remove(systemKey())).isTrue();
        assertThat(documentation.find(systemKey())).isEmpty();
        assertThat(documentation.remove(systemKey())).describedAs("gone already").isFalse();
        assertThat(documentation.find(otherTemplate))
                .describedAs("the template is part of the key: this is how a template switch's leftover goes")
                .isPresent();
    }

    @Test
    void removeSubject_takesEverySetOfIt() {
        documentation.replace(setOf(componentKey("orders-intake"), 1, page("1-intro", "why.md", "Why", 1)));
        documentation.replace(setOf(new CustomSetKey(site, SubjectKind.COMPONENT, "orders", "orders-intake",
                SourceFormat.HTML, "arc42", "6-runtime-view", "configuration-reference"), 2,
                page("6-runtime-view", "index.html", null, 0)));
        documentation.replace(setOf(systemKey(), 3, page("1-intro", "goals.md", "Goals", 1)));

        assertThat(documentation.removeSubject(componentKey("orders-intake").subject())).isEqualTo(2);
        assertThat(documentation.of(site, "orders").documentedComponents()).isEmpty();
        assertThat(documentation.find(systemKey())).describedAs("the system's own set is another subject")
                .isPresent();
    }

    @Test
    void removeSystem_takesEverySetOfTheSystemOnThatSiteAndItsDeployments() {
        String otherSite = "another-" + site;
        CustomSetKey shipping = new CustomSetKey(site, SubjectKind.SYSTEM, "shipping", null,
                SourceFormat.MARKDOWN, "arc42", null, null);
        CustomSetKey ordersElsewhere = new CustomSetKey(otherSite, SubjectKind.SYSTEM, "orders", null,
                SourceFormat.MARKDOWN, "arc42", null, null);
        documentation.replace(setOf(systemKey(), 61, page("1-intro", "goals.md", "Goals", 1)));
        documentation.replace(setOf(componentKey("orders-intake"), 62, page("1-intro", "why.md", "Why", 1)));
        documentation.replace(micrositeOf(micrositeKey(), 63, "Configuration Reference"));
        documentation.replace(setOf(shipping, 64, page("1-intro", "goals.md", "Goals", 1)));
        documentation.replace(setOf(ordersElsewhere, 65, page("1-intro", "goals.md", "Goals", 1)));

        List<String> removed = documentation.removeSystem(site, "orders");

        assertThat(removed).containsExactlyInAnyOrder("current/docs/61/bundle.zip", "current/docs/62/bundle.zip",
                "current/docs/63/bundle.zip");
        assertThat(documentation.of(site, "orders").isEmpty()).isTrue();
        assertThat(documentation.find(shipping)).describedAs("another system of the site").isPresent();
        assertThat(documentation.find(ordersElsewhere)).describedAs("the same system on another site").isPresent();
        assertThat(documentation.deploymentsOf(site)).containsExactly(
                new SubjectDeployment(site, "shipping", null, AWAITING_DEPLOYMENT));
        assertThat(documentation.deploymentsOf(otherSite)).containsExactly(
                new SubjectDeployment(otherSite, "orders", null, AWAITING_DEPLOYMENT));
    }

    /**
     * A static site's tree names no system and follows no template, and is still one set: a second upload
     * replaces it rather than adding another, it is none of the site's subjects, and it records no deployment.
     */
    @Test
    void replace_whenTheSetIsAStaticSitesTree_thenItIsOneSetNamingNoSystem() {
        CustomSetKey tree = CustomSetKey.ofSite(site);
        documentation.replace(setOf(tree, 1, new CustomPage("", "intro/why.md", null, 0, false)));
        documentation.replace(setOf(tree, 2, new CustomPage("", "intro/how.md", null, 0, false),
                new CustomPage("", "index.md", null, 0, false)));

        CustomSet stored = documentation.find(tree).orElseThrow();
        assertThat(stored.revision()).isEqualTo(2);
        assertThat(stored.key()).isEqualTo(tree);
        assertThat(stored.pages()).extracting(CustomPage::path).containsExactlyInAnyOrder("intro/how.md", "index.md");
        assertThat(documentation.subjectsOf(site)).isEmpty();
        assertThat(documentation.deploymentsOf(site)).isEmpty();
        assertThat(documentation.remove(tree)).isTrue();
        assertThat(documentation.find(tree)).isEmpty();
    }

    /** An upload records a new system - and component - as awaiting deployment. */
    @Test
    void replace_recordsANewSubjectAsAwaitingDeployment() {
        documentation.replace(setOf(componentKey("orders-intake"), 1, page("1-intro", "why.md", "Why", 1)));

        assertThat(documentation.deploymentsOf(site)).containsExactlyInAnyOrder(
                new SubjectDeployment(site, "orders", null, AWAITING_DEPLOYMENT),
                new SubjectDeployment(site, "orders", "orders-intake", AWAITING_DEPLOYMENT));
    }

    @Test
    void markDeployed_movesAnAwaitedSubjectOnce() {
        documentation.replace(setOf(componentKey("orders-intake"), 1, page("1-intro", "why.md", "Why", 1)));

        assertThat(documentation.markDeployed(site, "orders", "orders-intake", NOW)).isTrue();
        assertThat(documentation.markDeployed(site, "orders", "orders-intake", NOW))
                .describedAs("deployed already").isFalse();
        assertThat(documentation.deploymentsOf(site)).containsExactlyInAnyOrder(
                new SubjectDeployment(site, "orders", null, AWAITING_DEPLOYMENT),
                new SubjectDeployment(site, "orders", "orders-intake", DEPLOYED));
    }

    /** A deployed subject takes every new upload and stays deployed. */
    @Test
    void replace_whenTheSubjectIsDeployed_thenItStaysDeployed() {
        CustomSetKey key = componentKey("orders-intake");
        documentation.replace(setOf(key, 1, page("1-intro", "why.md", "Why", 1)));
        documentation.markDeployed(site, "orders", "orders-intake", NOW);

        documentation.replace(setOf(key, 2, page("1-intro", "why.md", "Why", 1)));

        assertThat(documentation.deploymentsOf(site))
                .contains(new SubjectDeployment(site, "orders", "orders-intake", DEPLOYED));
    }

    @Test
    void removeDepartedComponent_takesItsSetsAndLeavesItUndeployedAndTheRestOfTheSystemAlone() {
        documentation.replace(setOf(componentKey("orders-intake"), 1, page("1-intro", "why.md", "Why", 1)));
        documentation.replace(setOf(systemKey(), 2, page("1-intro", "goals.md", "Goals", 1)));
        documentation.markDeployed(site, "orders", "orders-intake", NOW);

        List<String> removed = documentation.removeDepartedComponent(site, "orders", "orders-intake", NOW);

        assertThat(removed).containsExactly("current/docs/1/bundle.zip");
        assertThat(documentation.find(componentKey("orders-intake"))).isEmpty();
        assertThat(documentation.find(systemKey())).describedAs("the system's own set is another subject")
                .isPresent();
        assertThat(documentation.deploymentsOf(site)).containsExactlyInAnyOrder(
                new SubjectDeployment(site, "orders", null, AWAITING_DEPLOYMENT),
                new SubjectDeployment(site, "orders", "orders-intake", UNDEPLOYED));
    }

    /** Uploading for an undeployed subject starts it over as awaiting deployment, and its new documentation stands. */
    @Test
    void replace_whenTheSubjectIsUndeployed_thenItIsAwaitingDeploymentAgain() {
        CustomSetKey key = componentKey("orders-intake");
        documentation.replace(setOf(key, 1, page("1-intro", "why.md", "Why", 1)));
        documentation.markDeployed(site, "orders", "orders-intake", NOW);
        documentation.removeDepartedComponent(site, "orders", "orders-intake", NOW);

        documentation.replace(setOf(key, 2, page("1-intro", "why.md", "Why", 1)));

        assertThat(documentation.deploymentsOf(site))
                .contains(new SubjectDeployment(site, "orders", "orders-intake", AWAITING_DEPLOYMENT));
        assertThat(documentation.find(key)).isPresent();
    }

    /** An undeployed subject that is deployed again is deployed. */
    @Test
    void markDeployed_movesAnUndeployedSubject() {
        documentation.replace(setOf(componentKey("orders-intake"), 1, page("1-intro", "why.md", "Why", 1)));
        documentation.markDeployed(site, "orders", "orders-intake", NOW);
        documentation.removeDepartedComponent(site, "orders", "orders-intake", NOW);

        assertThat(documentation.markDeployed(site, "orders", "orders-intake", NOW)).isTrue();
        assertThat(documentation.deploymentsOf(site))
                .contains(new SubjectDeployment(site, "orders", "orders-intake", DEPLOYED));
    }

    /** A component never seen deployed is not removed for missing from the model. */
    @Test
    void removeDepartedComponent_whenItWasNeverDeployed_thenNothingIsRemoved() {
        documentation.replace(setOf(componentKey("orders-intake"), 1, page("1-intro", "why.md", "Why", 1)));

        assertThat(documentation.removeDepartedComponent(site, "orders", "orders-intake", NOW)).isEmpty();
        assertThat(documentation.find(componentKey("orders-intake"))).isPresent();
    }

    @Test
    void removeDepartedSystem_takesTheSystemAndItsComponentsAndLeavesItsLibraries() {
        documentation.replace(setOf(componentKey("orders-intake"), 1, page("1-intro", "why.md", "Why", 1)));
        documentation.replace(setOf(systemKey(), 2, page("1-intro", "goals.md", "Goals", 1)));
        documentation.replace(setOf(new CustomSetKey(site, SubjectKind.LIBRARY, "orders", "orders-commons",
                SourceFormat.MARKDOWN, "arc42", null, null), 3, page("1-intro", "why.md", "Why", 1)));
        documentation.markDeployed(site, "orders", null, NOW);
        documentation.markDeployed(site, "orders", "orders-intake", NOW);

        List<String> removed = documentation.removeDepartedSystem(site, "orders", NOW);

        assertThat(removed).hasSize(2);
        assertThat(documentation.of(site, "orders").sets())
                .extracting(set -> set.key().kind(), set -> set.key().name())
                .containsExactly(tuple(SubjectKind.LIBRARY, "orders-commons"));
        assertThat(documentation.deploymentsOf(site)).containsExactlyInAnyOrder(
                new SubjectDeployment(site, "orders", null, UNDEPLOYED),
                new SubjectDeployment(site, "orders", "orders-intake", UNDEPLOYED));
    }

    /** Rechecked under the lock: an upload for a new component may have arrived since the model was read. */
    @Test
    void removeDepartedSystem_whenAComponentIsAwaitingDeployment_thenNothingIsRemoved() {
        documentation.replace(setOf(componentKey("orders-intake"), 1, page("1-intro", "why.md", "Why", 1)));
        documentation.replace(setOf(componentKey("orders-billing"), 2, page("1-intro", "why.md", "Why", 1)));
        documentation.markDeployed(site, "orders", null, NOW);
        documentation.markDeployed(site, "orders", "orders-intake", NOW);

        assertThat(documentation.removeDepartedSystem(site, "orders", NOW)).isEmpty();
        assertThat(documentation.of(site, "orders").sets()).hasSize(2);
        assertThat(documentation.deploymentsOf(site)).containsExactlyInAnyOrder(
                new SubjectDeployment(site, "orders", null, DEPLOYED),
                new SubjectDeployment(site, "orders", "orders-intake", DEPLOYED),
                new SubjectDeployment(site, "orders", "orders-billing", AWAITING_DEPLOYMENT));
    }

    @Test
    void removeDepartedSystem_whenItWasNeverDeployed_thenNothingIsRemoved() {
        documentation.replace(setOf(systemKey(), 1, page("1-intro", "goals.md", "Goals", 1)));

        assertThat(documentation.removeDepartedSystem(site, "orders", NOW)).isEmpty();
        assertThat(documentation.find(systemKey())).isPresent();
    }

    /** Removing a component's documentation by hand forgets its deployment too; removing a system, all of them. */
    @Test
    void removeSubjectAndRemoveSystem_takeTheDeploymentStatesWithThem() {
        documentation.replace(setOf(componentKey("orders-intake"), 1, page("1-intro", "why.md", "Why", 1)));

        documentation.removeSubject(componentKey("orders-intake").subject());
        assertThat(documentation.deploymentsOf(site)).containsExactlyInAnyOrder(
                new SubjectDeployment(site, "orders", null, AWAITING_DEPLOYMENT));

        documentation.removeSystem(site, "orders");
        assertThat(documentation.deploymentsOf(site)).isEmpty();
    }

    /**
     * <b>What the search index run asks for.</b> A microsite's pages are in no content tree, so indexing a
     * site means asking for its microsites once - every subject's, and no markdown set among them.
     */
    @Test
    void micrositesOf_isEveryUploadedMicrositeOfTheSiteAndNothingElse() {
        documentation.replace(setOf(systemKey(), 50, page("1-intro", "goals.md", "Goals", 1)));
        documentation.replace(micrositeOf(micrositeKey(), 51, "Configuration Reference"));
        documentation.replace(micrositeOf(new CustomSetKey(site, SubjectKind.SYSTEM, "orders", null,
                SourceFormat.HTML, "arc42", "6-runtime-view", "traces"), 52, "Traces"));

        assertThat(documentation.micrositesOf(site))
                .extracting(set -> set.key().topic(), CustomSet::label)
                .containsExactly(tuple("configuration-reference", "Configuration Reference"),
                        tuple("traces", "Traces"));
        assertThat(documentation.micrositesOf("another-site")).isEmpty();
    }

    @Test
    void allObjectKeys_namesWhatTheSweepMayNotDelete() {
        documentation.replace(setOf(systemKey(), 42, page("1-intro", "goals.md", "Goals", 1)));

        assertThat(documentation.allObjectKeys()).contains("current/docs/42/bundle.zip");
    }

    @Test
    void aPagesOrder_isTheOneItWasStoredWith() {
        documentation.replace(setOf(systemKey(), 1,
                page("2-constraints", "zulu.md", "Alpha", 1),
                page("2-constraints", "alpha.md", "Zulu", 2)));

        Optional<CustomSet> read = documentation.find(systemKey());

        assertThat(read.orElseThrow().pagesOf("2-constraints"))
                .describedAs("the assigned position decides, not the file name")
                .extracting(CustomPage::fileName).containsExactly("zulu.md", "alpha.md");
    }
}
