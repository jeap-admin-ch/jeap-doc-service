package ch.admin.bit.jeap.doc.web.api.upload.docs;

import ch.admin.bit.jeap.doc.domain.upload.DocumentationSubject;
import ch.admin.bit.jeap.doc.domain.upload.DocumentationUpload;
import ch.admin.bit.jeap.doc.domain.upload.DocumentationUploadDescriptor;
import ch.admin.bit.jeap.doc.domain.upload.InvalidUploadException;
import ch.admin.bit.jeap.doc.domain.upload.UploadReceipt;
import ch.admin.bit.jeap.doc.domain.upload.validation.FindingCode;
import ch.admin.bit.jeap.doc.domain.upload.validation.StructureFinding;
import ch.admin.bit.jeap.doc.domain.upload.validation.StructureReport;
import ch.admin.bit.jeap.doc.web.WebSliceTestBase;
import ch.admin.bit.jeap.doc.web.api.upload.UploadPaths;
import ch.admin.bit.jeap.security.resource.semanticAuthentication.SemanticApplicationRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.SYSTEM;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.bundle;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.componentDocs;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.systemDocs;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.uploadOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * The upload endpoint's HTTP contract and who may call it.
 * <p>
 * A slice, not a unit test: the parameter interceptors, the binding of the request parameters, the exception
 * handler and {@code @PreAuthorize} only act on a request that goes through Spring MVC. Which descriptor is
 * valid is {@code DocumentationUploadDescriptorTest}'s, and which status each reason gets is
 * {@code UploadExceptionHandlerTest}'s.
 */
class DocumentationUploadControllerWebTest extends WebSliceTestBase {

    private static final String HANDBOOK = "handbook";

    @Test
    void upload_whenTheBundleIsStored_thenCreated() {
        UUID uploadId = UUID.randomUUID();
        receives(true);

        MvcTestResult result = mvc.perform(uploadOf(uploadId, systemDocs(), bundle("# Why"))
                .with(withRoles(uploadsRole(SYSTEM, "write"))));

        assertThat(result).hasStatus(201).hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);
        assertThat(result).bodyJson().extractingPath("$.uploadId").isEqualTo(uploadId.toString());
        assertThat(result).bodyJson().extractingPath("$.state").isEqualTo("UPLOADING");
    }

    /** A repetition of an upload that was stored already created nothing. */
    @Test
    void upload_whenTheUploadWasStoredBefore_thenOk() {
        receives(false);

        assertThat(mvc.perform(uploadOf(UUID.randomUUID(), systemDocs(), bundle("# Why"))
                .with(withRoles(uploadsRole(SYSTEM, "write")))))
                .hasStatus(200);
    }

    /** A set refused over its structure carries the findings, in the shape the validation endpoint uses. */
    @Test
    void upload_whenTheSetWouldNotBePublished_thenUnprocessableWithTheFindings() {
        when(uploadService.receive(any(), any(), any(), anyLong())).thenThrow(InvalidUploadException.structureInvalid(
                new StructureReport("arc42", 1, 0, List.of("1-intro"), List.of("md"), List.of(),
                        List.of(new StructureFinding(FindingCode.UNKNOWN_CHAPTER, "13-appendix/extra.md",
                                "No chapter.")), 0)));

        MvcTestResult result = mvc.perform(uploadOf(UUID.randomUUID(), systemDocs(), bundle("# Why"))
                .with(withRoles(uploadsRole(SYSTEM, "write"))));

        assertThat(result).hasStatus(422).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("STRUCTURE_INVALID");
        assertThat(result).bodyJson().extractingPath("$.findings[0].path").isEqualTo("13-appendix/extra.md");
        assertThat(result).bodyJson().extractingPath("$.allowedFolders[0]").isEqualTo("1-intro");
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("would not be published");
    }

    /**
     * A request the endpoint refuses before the domain sees it, one per shape of refusal. The misspelled
     * parameter is reported as the typo it is rather than as the missing parameter it hides, because the
     * interceptor runs before the parameters are bound; and a system's upload without a system is told so
     * rather than refused by a role check that has no system to check.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedRequests")
    void upload_whenTheRequestIsWrong_thenTheProblemDocumentSaysWhat(String description,
                                                                    Consumer<Map<String, String>> change,
                                                                    String code, String named) {
        Map<String, String> parameters = componentDocs();
        change.accept(parameters);

        MvcTestResult result = mvc.perform(uploadOf(UUID.randomUUID(), parameters, bundle("# Why"))
                .with(withRoles(uploadsRole(SYSTEM, "write"))));

        assertThat(result).hasStatus(400).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.type").isEqualTo(UploadExceptionHandler.PROBLEM_TYPE);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains(named);
        verifyNoInteractions(uploadService);
    }

    static Stream<Arguments> refusedRequests() {
        return Stream.of(
                refused("a misspelled parameter", parameters -> {
                    parameters.remove("source-format");
                    parameters.put("sourceFormat", "markdown");
                }, "UNKNOWN_PARAMETER", "sourceFormat"),
                refused("no system", parameters -> parameters.remove("system"), "MISSING_PARAMETER", "system"),
                refused("a required parameter missing", parameters -> parameters.remove("source-ref"),
                        "MISSING_PARAMETER", "source-ref"),
                refused("a descriptor rule broken", parameters -> parameters.remove("component"),
                        "MISSING_PARAMETER", "component"),
                refused("a timestamp that is none", parameters -> parameters.put("source-timestamp", "yesterday"),
                        "INVALID_PARAMETER_VALUE", "source-timestamp"));
    }

    private static Arguments refused(String description, Consumer<Map<String, String>> change, String code,
                                     String named) {
        return Arguments.of(description, change, code, named);
    }

    /**
     * Content-Length is mandatory, and a bundle that announces more than is accepted is refused before it is
     * read. MockMvc sends no length for a request without content; the real container's view of a chunked
     * request is the same -1, which this does not exercise.
     */
    @Test
    void upload_whenTheSizeIsNotAnnounced_thenLengthRequired() {
        MockHttpServletRequestBuilder request = put(UploadPaths.DOCS + "/{uploadId}", UUID.randomUUID())
                .contentType("application/zip");
        systemDocs().forEach(request::param);

        MvcTestResult result = mvc.perform(request.with(withRoles(uploadsRole(SYSTEM, "write"))));

        assertThat(result).hasStatus(411);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("LENGTH_REQUIRED");
        verifyNoInteractions(uploadService);
    }

    @Test
    void upload_whenTheAnnouncedSizeIsLargerThanAccepted_thenContentTooLarge() {
        MvcTestResult result = mvc.perform(uploadOf(UUID.randomUUID(), systemDocs(), new byte[128 * 1024])
                .with(withRoles(uploadsRole(SYSTEM, "write"))));

        assertThat(result).hasStatus(413);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("SIZE_LIMIT_EXCEEDED");
        verifyNoInteractions(uploadService);
    }

    @Test
    void upload_whenTheBodyIsNoZip_thenUnsupportedMediaType() {
        assertThat(mvc.perform(uploadOf(UUID.randomUUID(), systemDocs(), "{}".getBytes())
                .contentType(MediaType.APPLICATION_JSON)
                .with(withRoles(uploadsRole(SYSTEM, "write")))))
                .hasStatus(415);
        verifyNoInteractions(uploadService);
    }

    /**
     * Who may upload what: a system's documentation with the upload role of that system, a static site's tree
     * with the site upload role of that site or of every site - and neither with the other's role.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("uploaders")
    void upload_thenOnlyTheRoleForTheSubjectMayUpload(String description, Map<String, String> parameters,
                                                     SemanticApplicationRole role, int status) {
        receives(true);

        assertThat(mvc.perform(uploadOf(UUID.randomUUID(), parameters, bundle("# Why")).with(withRoles(role))))
                .hasStatus(status);
    }

    static Stream<Arguments> uploaders() {
        return Stream.of(
                Arguments.of("the system's role", systemDocs(), uploadsRole(SYSTEM, "write"), 201),
                Arguments.of("another system's role", systemDocs(), uploadsRole("shipping", "write"), 403),
                Arguments.of("a read role", systemDocs(), role(null, "docs", "read"), 403),
                Arguments.of("a site's role on a system", systemDocs(), siteUploadsRole(null), 403),
                Arguments.of("the site's role", siteDocs(), siteUploadsRole(HANDBOOK), 201),
                Arguments.of("every site's role", siteDocs(), siteUploadsRole(null), 201),
                Arguments.of("another site's role", siteDocs(), siteUploadsRole("catalog"), 403),
                Arguments.of("a system's role on a site", siteDocs(), uploadsRole(HANDBOOK, "write"), 403));
    }

    @Test
    void status_whenTheUploadIsKnown_thenAnsweredWithWhatItDocuments() {
        UUID uploadId = UUID.randomUUID();
        DocumentationUploadDescriptor descriptor = descriptorOf(componentDocs());
        when(uploadService.statusOf(uploadId, SYSTEM, null))
                .thenReturn(Optional.of(DocumentationUpload.received(uploadId,
                        DocumentationSubject.of(descriptor), descriptor, NOW)));

        MvcTestResult result = mvc.perform(get(UploadPaths.DOCS + "/{uploadId}", uploadId).param("system", SYSTEM)
                .with(withRoles(uploadsRole(SYSTEM, "write"))));

        assertThat(result).hasStatus(200);
        assertThat(result).bodyJson().extractingPath("$.uploadId").isEqualTo(uploadId.toString());
        assertThat(result).bodyJson().extractingPath("$.type").isEqualTo("component-docs");
    }

    @Test
    void status_whenTheUploadIsUnknown_thenNotFound() {
        when(uploadService.statusOf(any(), any(), any())).thenReturn(Optional.empty());

        assertThat(mvc.perform(get(UploadPaths.DOCS + "/{uploadId}", UUID.randomUUID()).param("system", SYSTEM)
                .with(withRoles(uploadsRole(SYSTEM, "write")))))
                .hasStatus(404);
    }

    /** A system's upload is read with that system's role, a static site's with that site's. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("readers")
    void status_thenOnlyTheRoleForTheSubjectMayRead(String description, String parameter, String value,
                                                   SemanticApplicationRole role, int status) {
        DocumentationUploadDescriptor descriptor = descriptorOf(componentDocs());
        when(uploadService.statusOf(any(), any(), any())).thenReturn(Optional.of(DocumentationUpload.received(
                UUID.randomUUID(), DocumentationSubject.of(descriptor), descriptor, NOW)));

        assertThat(mvc.perform(get(UploadPaths.DOCS + "/{uploadId}", UUID.randomUUID()).param(parameter, value)
                .with(withRoles(role))))
                .hasStatus(status);
    }

    static Stream<Arguments> readers() {
        return Stream.of(
                Arguments.of("the system's role", "system", SYSTEM, uploadsRole(SYSTEM, "write"), 200),
                Arguments.of("another system's role", "system", SYSTEM, uploadsRole("shipping", "write"), 403),
                Arguments.of("the site's role", "site", HANDBOOK, siteUploadsRole(HANDBOOK), 200),
                Arguments.of("another site's role", "site", HANDBOOK, siteUploadsRole("catalog"), 403));
    }

    /** The parameters of a static site's tree, as its doc workflow sends them: no system and no template. */
    private static Map<String, String> siteDocs() {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("site", HANDBOOK);
        parameters.put("type", "site-docs");
        parameters.put("source-format", "markdown");
        parameters.put("source-repository", "ssh://git@bitbucket.example.ch/handbook/handbook.git");
        parameters.put("source-revision", "9a1c2f8");
        parameters.put("source-ref", "main");
        parameters.put("source-timestamp", "2026-08-21T09:12:00+02:00");
        return parameters;
    }

    /** The service takes the upload over, as the one it receives describes it. */
    private void receives(boolean stored) {
        when(uploadService.receive(any(), any(), any(), anyLong()))
                .thenAnswer(call -> new UploadReceipt(received(call.getArgument(0), call.getArgument(1)), stored));
    }

    private static DocumentationUpload received(UUID uploadId, DocumentationUploadDescriptor descriptor) {
        return DocumentationUpload.received(uploadId, DocumentationSubject.of(descriptor), descriptor, NOW);
    }

    private static DocumentationUploadDescriptor descriptorOf(Map<String, String> parameters) {
        return DocumentationUploadDto.builder()
                .type(DocumentationTypeDto.fromParameterValue(parameters.get("type")))
                .system(parameters.get("system"))
                .component(parameters.get("component"))
                .template(parameters.get("template"))
                .sourceFormat(SourceFormatDto.fromParameterValue(parameters.get("source-format")))
                .version(parameters.get("version"))
                .sourceRepository(parameters.get("source-repository"))
                .sourceRevision(parameters.get("source-revision"))
                .sourceRef(parameters.get("source-ref"))
                .sourceTimestamp(java.time.OffsetDateTime.parse(parameters.get("source-timestamp")))
                .build()
                .toDescriptor();
    }
}
