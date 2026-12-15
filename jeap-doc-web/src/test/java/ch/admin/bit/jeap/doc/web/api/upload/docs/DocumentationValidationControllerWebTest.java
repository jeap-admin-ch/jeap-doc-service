package ch.admin.bit.jeap.doc.web.api.upload.docs;

import ch.admin.bit.jeap.doc.domain.upload.DocumentationType;
import ch.admin.bit.jeap.doc.domain.upload.InvalidUploadException;
import ch.admin.bit.jeap.doc.domain.upload.validation.FindingCode;
import ch.admin.bit.jeap.doc.domain.upload.validation.StructureFinding;
import ch.admin.bit.jeap.doc.domain.upload.validation.StructureReport;
import ch.admin.bit.jeap.doc.web.WebSliceTestBase;
import ch.admin.bit.jeap.doc.web.api.UploadProblems;
import ch.admin.bit.jeap.doc.web.api.upload.UploadPaths;
import ch.admin.bit.jeap.security.resource.semanticAuthentication.SemanticApplicationRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * The structure validation endpoint's HTTP contract: which status, which body shape, which parameters are
 * accepted, and who may ask.
 * <p>
 * A slice, not a unit test: the interceptors registered on this path, the exception handler, the content
 * negotiation and {@code @PreAuthorize} only act on a request that goes through Spring MVC. What the rules are
 * is {@code StructureValidationTest}'s, so the validation answers canned reports here; the path tree is read by
 * the real {@code PathTreeReader}, whose bounds {@code PathTreeReaderTest} covers.
 */
class DocumentationValidationControllerWebTest extends WebSliceTestBase {

    private static final String SYSTEM = "orders";
    private static final String PATH = UploadPaths.DOCS + DocumentationValidationController.VALIDATION_PATH;

    private static final StructureReport NOTHING_TO_REPORT = new StructureReport("arc42", 2, 1,
            List.of("1-intro", "9-architecture-decision-records"), List.of("md"), List.of(), List.of(), 0);

    private static final StructureReport MISFILED = new StructureReport("arc42", 3, 0, List.of("1-intro"),
            List.of("md"), List.of(), List.of(
            new StructureFinding(FindingCode.UNKNOWN_CHAPTER, "4-runtime-view/reactions.md", "No chapter."),
            new StructureFinding(FindingCode.RESERVED_NAME, "1-intro/index.md", "Reserved.")), 1);

    private static MockHttpServletRequestBuilder validationOf(String body) {
        return post(PATH)
                .param("type", "system-docs")
                .param("system", SYSTEM)
                .param("template", "arc42")
                .param("source-format", "markdown")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(withRoles(uploadsRole(SYSTEM, "write")));
    }

    /** A tree with nothing to report is 200, and the report says what is allowed and what was ignored. */
    @Test
    void validate_whenThereIsNothingToReport_thenOkWithTheReport() {
        when(structureValidation.validate(any(), any(), any())).thenReturn(NOTHING_TO_REPORT);

        MvcTestResult result = mvc.perform(validationOf("""
                {"paths": ["1-intro/goals.md", "5-building-block-view/design.md", "1-intro/.DS_Store"]}"""));

        assertThat(result).hasStatus(200).hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);
        assertThat(result).bodyJson().extractingPath("$.template").isEqualTo("arc42");
        assertThat(result).bodyJson().extractingPath("$.pathsChecked").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$.pathsIgnored").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.findings").asArray().isEmpty();
        assertThat(result).bodyJson().extractingPath("$.allowedFolders").asArray()
                .contains("9-architecture-decision-records");
        verify(structureValidation).validate(eq(null), any(),
                eq(List.of("1-intro/goals.md", "5-building-block-view/design.md", "1-intro/.DS_Store")));
    }

    /**
     * <b>A misfiled tree is 422, with the problem document the upload answers with.</b> The verdict is the
     * status line, so a pipeline branches on it.
     */
    @Test
    void validate_whenTheTreeIsMisfiled_thenUnprocessableWithTheFindings() {
        when(structureValidation.validate(any(), any(), any())).thenReturn(MISFILED);

        MvcTestResult result = mvc.perform(validationOf("{\"paths\": [\"4-runtime-view/reactions.md\"]}"));

        assertThat(result).hasStatus(422).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.type")
                .isEqualTo(DocumentationValidationController.PROBLEM_TYPE);
        assertThat(result).bodyJson().extractingPath("$.title").isEqualTo("The documentation structure is invalid");
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(422);
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("3 problems in 3 paths.");
        assertThat(result).bodyJson().extractingPath("$.findingsOmitted").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.findings[*].code").asArray()
                .containsExactly("UNKNOWN_CHAPTER", "RESERVED_NAME");
        assertThat(result).bodyJson().extractingPath("$.findings[0].path").isEqualTo("4-runtime-view/reactions.md");
    }

    /**
     * A client that asks for the problem document by name is answered rather than refused on content
     * negotiation - whichever of the two answers it gets.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void validate_whenTheProblemDocumentIsAccepted_thenNeitherAnswerIsRefused(boolean valid) {
        when(structureValidation.validate(any(), any(), any())).thenReturn(valid ? NOTHING_TO_REPORT : MISFILED);

        assertThat(mvc.perform(validationOf("{\"paths\": [\"1-intro/goals.md\"]}")
                .accept(MediaType.APPLICATION_PROBLEM_JSON)))
                .hasStatus(valid ? 200 : 422);
    }

    /**
     * A request the endpoint refuses before a path is validated, one per shape of refusal: each answers the
     * upload problem document with its code, so a pipeline reads the same field in every answer.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedRequests")
    void validate_whenTheRequestIsWrong_thenTheUploadProblemDocumentSaysWhat(String description,
                                                                           RequestBuilder request, int status,
                                                                           String code) {
        MvcTestResult result = mvc.perform(request);

        assertThat(result).hasStatus(status).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.type").isEqualTo(UploadProblems.PROBLEM_TYPE);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
        verifyNoInteractions(structureValidation);
    }

    static Stream<Arguments> refusedRequests() {
        String morePathsThanAllowed = IntStream.rangeClosed(0, 200)
                .mapToObj("\"1-intro/page-%d.md\""::formatted)
                .collect(Collectors.joining(","));
        return Stream.of(
                Arguments.of("no type", post(PATH).param("system", SYSTEM).param("template", "arc42")
                        .param("source-format", "markdown").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paths\": []}").with(withRoles(uploadsRole(SYSTEM, "write"))),
                        400, "MISSING_PARAMETER"),
                // Told so, rather than refused by a role check that has no system to check.
                Arguments.of("no system", post(PATH).param("type", "system-docs").param("template", "arc42")
                        .param("source-format", "markdown").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paths\": []}").with(withRoles(uploadsRole(SYSTEM, "write"))),
                        400, "MISSING_PARAMETER"),
                // A path tree does not depend on a commit, so an upload's provenance is a typo here.
                Arguments.of("a parameter only an upload takes", validationOf("{\"paths\": []}")
                        .param("source-revision", "0123456789abcdef"), 400, "UNKNOWN_PARAMETER"),
                Arguments.of("a body that is no path tree", validationOf("{\"paths\":"), 400,
                        "INVALID_PARAMETER_VALUE"),
                Arguments.of("more paths than are validated", validationOf("{\"paths\": [" + morePathsThanAllowed
                                                                           + "]}"), 413, "TOO_MANY_PATHS"),
                // The length decides, not the content: the body here would be answered if it were read.
                Arguments.of("a body announcing more than any tree", announcing(100_000_000L,
                        "{\"paths\": [\"1-intro/goals.md\"]}"), 413, "SIZE_LIMIT_EXCEEDED"));
    }

    /** A request that announces another length than it carries, as only a real client could send. */
    private static RequestBuilder announcing(long contentLength, String body) {
        return context -> {
            MockHttpServletRequest request = new MockHttpServletRequest(context, "POST", PATH) {
                @Override
                public long getContentLengthLong() {
                    return contentLength;
                }
            };
            request.setContentType(MediaType.APPLICATION_JSON_VALUE);
            request.setContent(body.getBytes(StandardCharsets.UTF_8));
            request.setParameter("type", "system-docs");
            request.setParameter("system", SYSTEM);
            request.setParameter("template", "arc42");
            request.setParameter("source-format", "markdown");
            return withRoles(uploadsRole(SYSTEM, "write")).postProcessRequest(request);
        };
    }

    /** A static site's tree is checked for the site: it names no system, and the site has to take it. */
    @Test
    void validate_whenATreeIsCheckedForAStaticSite_thenTheSiteHasToTakeIt() {
        when(structureValidation.validate(any(), any(), any())).thenReturn(NOTHING_TO_REPORT);

        assertThat(mvc.perform(siteValidation("handbook").with(withRoles(siteUploadsRole("handbook")))))
                .hasStatus(200);
        verify(siteUploadRules).requireTheSiteTakes("handbook", DocumentationType.SITE_DOCS);
    }

    /** The dry run refuses what the upload refuses, with the upload's answer. */
    @Test
    void validate_whenTheSiteDoesNotTakeTheType_thenRefusedAsTheUploadWouldBe() {
        doThrow(InvalidUploadException.invalidValue("site", "default", "a static site"))
                .when(siteUploadRules).requireTheSiteTakes("default", DocumentationType.SITE_DOCS);

        MvcTestResult result = mvc.perform(siteValidation("default").with(withRoles(siteUploadsRole("default"))));

        assertThat(result).hasStatus(400);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_PARAMETER_VALUE");
        verifyNoInteractions(structureValidation);
    }

    /** Checking a tree is what a pipeline does before it uploads, so it takes the role the upload takes. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("checkers")
    void validate_thenOnlyTheRoleForTheSubjectMayCheck(String description, RequestBuilder request, int status) {
        when(structureValidation.validate(any(), any(), any())).thenReturn(NOTHING_TO_REPORT);

        assertThat(mvc.perform(request)).hasStatus(status);
    }

    static Stream<Arguments> checkers() {
        return Stream.of(
                Arguments.of("the system's role", systemValidation(uploadsRole(SYSTEM, "write")), 200),
                Arguments.of("another system's role", systemValidation(uploadsRole("shipping", "write")), 403),
                Arguments.of("a read role", systemValidation(sitesRole("read")), 403),
                Arguments.of("the site's role", siteValidation("handbook").with(withRoles(siteUploadsRole("handbook"))),
                        200),
                Arguments.of("another site's role",
                        siteValidation("handbook").with(withRoles(siteUploadsRole("catalog"))), 403));
    }

    private static RequestBuilder systemValidation(SemanticApplicationRole role) {
        return post(PATH).param("type", "system-docs").param("system", SYSTEM).param("template", "arc42")
                .param("source-format", "markdown").contentType(MediaType.APPLICATION_JSON)
                .content("{\"paths\": [\"1-intro/goals.md\"]}").with(withRoles(role));
    }

    private static MockHttpServletRequestBuilder siteValidation(String site) {
        return post(PATH).param("site", site).param("type", "site-docs").param("source-format", "markdown")
                .contentType(MediaType.APPLICATION_JSON).content("{\"paths\": [\"index.md\"]}");
    }
}
