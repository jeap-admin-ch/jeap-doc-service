package ch.admin.bit.jeap.doc.web.api.docs;

import ch.admin.bit.jeap.doc.domain.custom.CustomDocumentationRemoval;
import ch.admin.bit.jeap.doc.domain.custom.CustomSetKey;
import ch.admin.bit.jeap.doc.domain.custom.CustomSubject;
import ch.admin.bit.jeap.doc.domain.upload.InvalidUploadException;
import ch.admin.bit.jeap.doc.domain.upload.SourceFormat;
import ch.admin.bit.jeap.doc.domain.upload.SubjectKind;
import ch.admin.bit.jeap.doc.web.WebSliceTestBase;
import ch.admin.bit.jeap.doc.web.api.UploadProblems;
import ch.admin.bit.jeap.security.resource.semanticAuthentication.SemanticApplicationRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;

/**
 * The removal endpoints' HTTP contract and who may call them.
 * <p>
 * A slice, not a unit test: the parameter interceptors of each path, the binding, the exception handler and
 * {@code @PreAuthorize} only act on a request that goes through Spring MVC. What a removal takes away is
 * {@code CustomDocumentationRemovalTest}'s; one removal through the real database is
 * {@code CustomDocsRemovalIT}'s.
 */
class CustomDocsAdminControllerWebTest extends WebSliceTestBase {

    private static final String SYSTEM = "orders";
    private static final String HANDBOOK = "handbook";

    private static final CustomDocumentationRemoval.Removal ONE_REMOVED = new CustomDocumentationRemoval.Removal(1,
            true);

    private static MockHttpServletRequestBuilder removalOfASet() {
        return delete(DocsPaths.SETS)
                .param("type", "component-docs")
                .param("system", SYSTEM)
                .param("component", "orders-intake")
                .param("template", "arc42")
                .param("source-format", "markdown");
    }

    private static MockHttpServletRequestBuilder removalOfASubject() {
        return delete(DocsPaths.SUBJECTS)
                .param("type", "component-docs")
                .param("system", SYSTEM)
                .param("component", "orders-intake");
    }

    private static MockHttpServletRequestBuilder removalOfASystem() {
        return delete(DocsPaths.SYSTEMS).param("system", SYSTEM);
    }

    private static MockHttpServletRequestBuilder removalOfATree() {
        return delete(DocsPaths.SITES).param("site", HANDBOOK);
    }

    @Test
    void removeSet_thenTheNamedSetIsRemovedAndAnswered() {
        when(removal.removeSet(new CustomSetKey("default", SubjectKind.COMPONENT, SYSTEM, "orders-intake",
                SourceFormat.MARKDOWN, "arc42", null, null))).thenReturn(Optional.of(ONE_REMOVED));

        MvcTestResult result = mvc.perform(removalOfASet().with(withRoles(uploadsRole(SYSTEM, "write"))));

        assertThat(result).hasStatus(200);
        assertThat(result).bodyJson().extractingPath("$.setsRemoved").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.buildAsked").isEqualTo(true);
    }

    @Test
    void removeSet_whenThereIsNoSuchSet_thenNotFound() {
        when(removal.removeSet(any())).thenReturn(Optional.empty());

        assertThat(mvc.perform(removalOfASet().with(withRoles(uploadsRole(SYSTEM, "write"))))).hasStatus(404);
    }

    @Test
    void removeSubject_thenEverySetOfTheNamedSubjectIsRemovedAndCounted() {
        when(removal.removeSubject(new CustomSubject("default", SubjectKind.COMPONENT, SYSTEM, "orders-intake")))
                .thenReturn(new CustomDocumentationRemoval.Removal(2, true));

        MvcTestResult result = mvc.perform(removalOfASubject().with(withRoles(uploadsRole(SYSTEM, "write"))));

        assertThat(result).hasStatus(200);
        assertThat(result).bodyJson().extractingPath("$.setsRemoved").isEqualTo(2);
    }

    @Test
    void removeSystem_thenEverythingOfTheSystemIsRemovedAndCounted() {
        when(removal.removeSystem("default", SYSTEM)).thenReturn(new CustomDocumentationRemoval.Removal(4, false));

        MvcTestResult result = mvc.perform(removalOfASystem().with(withRoles(sitesRole("admin"))));

        assertThat(result).hasStatus(200);
        assertThat(result).bodyJson().extractingPath("$.setsRemoved").isEqualTo(4);
        assertThat(result).bodyJson().extractingPath("$.buildAsked").isEqualTo(false);
    }

    @Test
    void removeStaticSiteTree_thenTheTreeIsRemovedOrNotFound() {
        when(removal.removeStaticSiteTree(HANDBOOK)).thenReturn(Optional.of(ONE_REMOVED), Optional.empty());

        assertThat(mvc.perform(removalOfATree().with(withRoles(siteUploadsRole(HANDBOOK))))).hasStatus(200);
        assertThat(mvc.perform(removalOfATree().with(withRoles(siteUploadsRole(HANDBOOK))))).hasStatus(404);
    }

    /**
     * A request the endpoints refuse, one per shape of refusal: each is the upload problem document with its
     * code, and nothing is removed. An unknown parameter matters most here - {@code sitte=governance} would
     * fall through to the default site and remove that site's set.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedRequests")
    void remove_whenTheRequestIsWrong_thenTheProblemDocumentSaysWhatAndNothingIsRemoved(
            String description, MockHttpServletRequestBuilder request, String code) {
        MvcTestResult result = mvc.perform(request.with(withRoles(sitesRole("admin"))));

        assertThat(result).hasStatus(400).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.type").isEqualTo(UploadProblems.PROBLEM_TYPE);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
        verifyNoInteractions(removal);
    }

    static Stream<Arguments> refusedRequests() {
        return Stream.of(
                Arguments.of("a misspelt type", removalOfASet().param("type", "componet-docs"),
                        "INVALID_PARAMETER_VALUE"),
                Arguments.of("a misspelt source format", removalOfASet().param("source-format", "md"),
                        "INVALID_PARAMETER_VALUE"),
                Arguments.of("a location on Markdown", removalOfASet().param("location", "6-runtime-view"),
                        "INVALID_PARAMETER_VALUE"),
                Arguments.of("a misspelt site", removalOfASet().param("sitte", "governance"), "UNKNOWN_PARAMETER"),
                // Removed with its own endpoint, under the site's role, not under a system's.
                Arguments.of("a static site's tree as a set", delete(DocsPaths.SETS).param("site", HANDBOOK)
                        .param("type", "site-docs").param("system", "").param("template", "")
                        .param("source-format", "markdown"), "INVALID_PARAMETER_VALUE"),
                Arguments.of("a static site's tree as a subject", delete(DocsPaths.SUBJECTS).param("site", HANDBOOK)
                        .param("type", "site-docs").param("system", ""), "INVALID_PARAMETER_VALUE"),
                Arguments.of("a subject without its component", delete(DocsPaths.SUBJECTS)
                        .param("type", "component-docs").param("system", SYSTEM), "MISSING_PARAMETER"),
                // Removing a subject removes every set of it, so a template does not narrow it.
                Arguments.of("a subject narrowed by a template", removalOfASubject().param("template", "arc42"),
                        "UNKNOWN_PARAMETER"),
                Arguments.of("a system that is no slug", delete(DocsPaths.SYSTEMS).param("system", "Not A Slug"),
                        "INVALID_PARAMETER_VALUE"),
                Arguments.of("no system", delete(DocsPaths.SYSTEMS), "MISSING_PARAMETER"),
                Arguments.of("a system narrowed by a type", removalOfASystem().param("type", "system-docs"),
                        "UNKNOWN_PARAMETER"));
    }

    /** What the domain refuses is answered with the same problem document. */
    @Test
    void remove_whenTheDomainRefusesTheSite_thenTheProblemDocumentSaysWhy() {
        when(removal.removeSystem(anyString(), anyString()))
                .thenThrow(InvalidUploadException.unknownSite("catalog", "[default]"));
        when(removal.removeStaticSiteTree(anyString()))
                .thenThrow(InvalidUploadException.invalidValue("site", "default", "a static site"));

        MvcTestResult unknown = mvc.perform(removalOfASystem().param("site", "catalog")
                .with(withRoles(sitesRole("admin"))));
        MvcTestResult notStatic = mvc.perform(delete(DocsPaths.SITES).param("site", "default")
                .with(withRoles(sitesRole("admin"))));

        assertThat(unknown).hasStatus(400);
        assertThat(unknown).bodyJson().extractingPath("$.code").isEqualTo("UNKNOWN_SITE");
        assertThat(notStatic).hasStatus(400);
        assertThat(notStatic).bodyJson().extractingPath("$.code").isEqualTo("INVALID_PARAMETER_VALUE");
    }

    /**
     * Who may remove what. A set or a subject: the system's own pipeline, or the sites administrator for the
     * documentation nobody's pipeline can reach any more. Everything of a system: the administrator alone,
     * since several teams may own its components. A static site's tree: the role that uploads it, or the
     * administrator. A refused caller removes nothing.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("removers")
    void remove_thenOnlyTheRoleForWhatIsRemovedMayRemoveIt(String description,
                                                          MockHttpServletRequestBuilder request,
                                                          SemanticApplicationRole role, int status) {
        when(removal.removeSet(any())).thenReturn(Optional.of(ONE_REMOVED));
        when(removal.removeSubject(any())).thenReturn(ONE_REMOVED);
        when(removal.removeSystem(any(), any())).thenReturn(ONE_REMOVED);
        when(removal.removeStaticSiteTree(any())).thenReturn(Optional.of(ONE_REMOVED));

        assertThat(mvc.perform(request.with(withRoles(role)))).hasStatus(status);
        if (status == 403) {
            verifyNoInteractions(removal);
        }
    }

    static Stream<Arguments> removers() {
        SemanticApplicationRole system = uploadsRole(SYSTEM, "write");
        SemanticApplicationRole anotherSystem = uploadsRole("shipping", "write");
        SemanticApplicationRole admin = sitesRole("admin");
        return Stream.of(
                Arguments.of("a set, by the system", removalOfASet(), system, 200),
                Arguments.of("a set, by the administrator", removalOfASet(), admin, 200),
                Arguments.of("a set, by another system", removalOfASet(), anotherSystem, 403),
                Arguments.of("a set, by a reader", removalOfASet(), sitesRole("read"), 403),
                Arguments.of("a subject, by the system", removalOfASubject(), system, 200),
                Arguments.of("a subject, by the administrator", removalOfASubject(), admin, 200),
                Arguments.of("a subject, by another system", removalOfASubject(), anotherSystem, 403),
                Arguments.of("a system, by the administrator", removalOfASystem(), admin, 200),
                Arguments.of("a system, by the system", removalOfASystem(), system, 403),
                Arguments.of("a tree, by the site", removalOfATree(), siteUploadsRole(HANDBOOK), 200),
                Arguments.of("a tree, by the administrator", removalOfATree(), admin, 200),
                Arguments.of("a tree, by another site", removalOfATree(), siteUploadsRole("catalog"), 403),
                Arguments.of("a tree, by a system", removalOfATree(), uploadsRole(HANDBOOK, "write"), 403));
    }
}
