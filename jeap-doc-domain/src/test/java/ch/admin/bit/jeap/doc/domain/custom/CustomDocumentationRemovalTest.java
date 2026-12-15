package ch.admin.bit.jeap.doc.domain.custom;

import ch.admin.bit.jeap.doc.domain.DocumentationBuildTrigger;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.NoArchitectureModel;
import ch.admin.bit.jeap.doc.domain.NoCustomDocumentation;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.content.ContentSources;
import ch.admin.bit.jeap.doc.domain.content.StaticSiteContent;
import ch.admin.bit.jeap.doc.domain.content.SystemDocumentationContent;
import ch.admin.bit.jeap.doc.domain.port.CustomDocumentationRepository;
import ch.admin.bit.jeap.doc.domain.port.CustomDocumentationStorage;
import ch.admin.bit.jeap.doc.domain.upload.InvalidUploadException;
import ch.admin.bit.jeap.doc.domain.upload.SiteUploadRules;
import ch.admin.bit.jeap.doc.domain.upload.SourceFormat;
import ch.admin.bit.jeap.doc.domain.upload.SubjectKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * What a removal takes away - the rows and the objects they name - and that it asks for the part that published
 * them to be built, because nothing else takes a page off a published part.
 */
@ExtendWith(MockitoExtension.class)
class CustomDocumentationRemovalTest {

    private static final String SYSTEM = "orders";
    private static final String HANDBOOK = "handbook";

    @Mock
    private CustomDocumentationRepository documentation;
    @Mock
    private CustomDocumentationStorage storage;
    @Mock
    private DocumentationBuildTrigger buildTrigger;

    private CustomDocumentationRemoval removal() {
        SiteProperties.Site handbook = new SiteProperties.Site();
        handbook.setPerEnvironment(false);
        handbook.setContent(StaticSiteContent.SOURCE_ID);
        SiteProperties properties = new SiteProperties();
        properties.setSites(new LinkedHashMap<>(Map.of(Site.DEFAULT_SITE, new SiteProperties.Site(),
                HANDBOOK, handbook)));
        DocumentationSites sites = new DocumentationSites(properties);
        SiteUploadRules rules = new SiteUploadRules(sites, new ContentSources(List.of(
                new SystemDocumentationContent(new NoArchitectureModel(), new NoCustomDocumentation()),
                new StaticSiteContent()), sites));
        return new CustomDocumentationRemoval(documentation, storage, sites, buildTrigger, rules);
    }

    private static CustomSetKey key(SubjectKind kind, String name, String template) {
        return new CustomSetKey(Site.DEFAULT_SITE, kind, SYSTEM, name, SourceFormat.MARKDOWN, template, null, null);
    }

    private static CustomSet setOf(CustomSetKey key, String objectKey) {
        return new CustomSet(1L, key, null, 1, objectKey, "abc", 10,
                new CustomProvenance("docs", "main", "cafe", Instant.EPOCH, null, Instant.EPOCH), List.of(), null);
    }

    @Test
    void removeSet_thenTheSetAndItsObjectAreGoneAndABuildIsAskedFor() {
        CustomSetKey key = key(SubjectKind.SYSTEM, null, "arc42");
        when(documentation.find(key)).thenReturn(Optional.of(setOf(key, "current/docs/orders/1/bundle.zip")));

        assertThat(removal().removeSet(key)).contains(new CustomDocumentationRemoval.Removal(1, true));

        verify(documentation).remove(key);
        verify(storage).delete("current/docs/orders/1/bundle.zip");
        verify(buildTrigger).requestBecauseOfUpload(Site.DEFAULT_SITE, SYSTEM);
    }

    @Test
    void removeSet_whenThereIsNoSuchSet_thenNothingIsRemovedAndNoBuildIsAskedFor() {
        CustomSetKey key = key(SubjectKind.COMPONENT, "never-documented", "arc42");
        when(documentation.find(key)).thenReturn(Optional.empty());

        assertThat(removal().removeSet(key)).isEmpty();

        verify(documentation, never()).remove(any());
        verifyNoInteractions(storage, buildTrigger);
    }

    /** The rows name the objects: once they are gone the object is unreachable, and the sweep takes it. */
    @Test
    void removeSet_whenTheObjectCannotBeDeleted_thenTheSetIsRemovedAllTheSame() {
        CustomSetKey key = key(SubjectKind.SYSTEM, null, "arc42");
        when(documentation.find(key)).thenReturn(Optional.of(setOf(key, "current/docs/orders/1/bundle.zip")));
        doThrow(new IllegalStateException("no storage")).when(storage).delete(anyString());

        assertThat(removal().removeSet(key)).contains(new CustomDocumentationRemoval.Removal(1, true));
    }

    /** A caller told the build was asked for would wait for a publication nobody requested. */
    @Test
    void removeSet_whenTheBuildCannotBeAskedFor_thenTheAnswerSaysSo() {
        CustomSetKey key = key(SubjectKind.SYSTEM, null, "arc42");
        when(documentation.find(key)).thenReturn(Optional.of(setOf(key, "current/docs/orders/1/bundle.zip")));
        doThrow(new IllegalStateException("no database")).when(buildTrigger).requestBecauseOfUpload(any(), any());

        assertThat(removal().removeSet(key)).contains(new CustomDocumentationRemoval.Removal(1, false));
    }

    @Test
    void removeSet_whenItIsAStaticSitesTree_thenRefused() {
        assertThatThrownBy(() -> removal().removeSet(CustomSetKey.ofSite(HANDBOOK)))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(documentation);
    }

    /** Which sites exist is configuration, so a removal naming another one is refused rather than not found. */
    @Test
    void remove_whenTheSiteIsNotConfigured_thenRefusedNamingTheSitesThatAre() {
        assertThatThrownBy(() -> removal().removeSystem("catalog", SYSTEM))
                .isInstanceOfSatisfying(InvalidUploadException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(InvalidUploadException.Code.UNKNOWN_SITE);
                    assertThat(e.getMessage()).contains("catalog").contains(HANDBOOK);
                });
        verifyNoInteractions(documentation);
    }

    /** Every set of the subject, whatever its template, and not the sets of another subject of the system. */
    @Test
    void removeSubject_thenEverySetOfItAndTheirObjectsAreGone() {
        CustomSetKey arc42 = key(SubjectKind.COMPONENT, "orders-intake", "arc42");
        CustomSetKey other = key(SubjectKind.COMPONENT, "orders-intake", "something-else");
        CustomSetKey system = key(SubjectKind.SYSTEM, null, "arc42");
        when(documentation.of(Site.DEFAULT_SITE, SYSTEM)).thenReturn(new CustomDocumentation(List.of(
                setOf(arc42, "a.zip"), setOf(other, "b.zip"), setOf(system, "c.zip"))));
        when(documentation.removeSubject(arc42.subject())).thenReturn(2);

        assertThat(removal().removeSubject(arc42.subject()))
                .isEqualTo(new CustomDocumentationRemoval.Removal(2, true));

        verify(storage).delete("a.zip");
        verify(storage).delete("b.zip");
        verify(storage, never()).delete("c.zip");
        verify(buildTrigger).requestBecauseOfUpload(Site.DEFAULT_SITE, SYSTEM);
    }

    /** Nothing is inferred from the absence of a set: removing a subject answers what it found. */
    @Test
    void removeSubject_whenNothingIsDocumentedForIt_thenNoneRemoved() {
        CustomSubject subject = new CustomSubject(Site.DEFAULT_SITE, SubjectKind.LIBRARY, SYSTEM, "never");
        when(documentation.of(Site.DEFAULT_SITE, SYSTEM)).thenReturn(CustomDocumentation.nothing());

        assertThat(removal().removeSubject(subject).setsRemoved()).isZero();
    }

    @Test
    void removeSystem_thenEverythingOfItIsGoneAndCounted() {
        when(documentation.removeSystem(Site.DEFAULT_SITE, SYSTEM)).thenReturn(List.of("a.zip", "b.zip"));

        assertThat(removal().removeSystem(Site.DEFAULT_SITE, SYSTEM))
                .isEqualTo(new CustomDocumentationRemoval.Removal(2, true));

        verify(storage).delete("a.zip");
        verify(storage).delete("b.zip");
        verify(buildTrigger).requestBecauseOfUpload(Site.DEFAULT_SITE, SYSTEM);
    }

    @Test
    void removeStaticSiteTree_thenTheTreeIsGoneAndTheSiteIsBuilt() {
        CustomSetKey tree = CustomSetKey.ofSite(HANDBOOK);
        when(documentation.find(tree)).thenReturn(Optional.of(setOf(tree, "current/site/handbook/1/bundle.zip")));

        assertThat(removal().removeStaticSiteTree(HANDBOOK)).contains(new CustomDocumentationRemoval.Removal(1, true));

        verify(documentation).remove(tree);
        verify(storage).delete("current/site/handbook/1/bundle.zip");
        verify(buildTrigger).requestBecauseOfUpload(HANDBOOK, null);
    }

    @Test
    void removeStaticSiteTree_whenTheSiteHasNoTree_thenNothing() {
        when(documentation.find(CustomSetKey.ofSite(HANDBOOK))).thenReturn(Optional.empty());

        assertThat(removal().removeStaticSiteTree(HANDBOOK)).isEmpty();
        verifyNoInteractions(buildTrigger);
    }

    /** Only a static site has a tree uploaded for it. */
    @Test
    void removeStaticSiteTree_whenTheSiteIsNotAStaticSite_thenRefused() {
        assertThatThrownBy(() -> removal().removeStaticSiteTree(Site.DEFAULT_SITE))
                .isInstanceOfSatisfying(InvalidUploadException.class, e -> assertThat(e.getCode())
                        .isEqualTo(InvalidUploadException.Code.INVALID_PARAMETER_VALUE));
        verifyNoInteractions(documentation);
    }
}
