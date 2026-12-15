package ch.admin.bit.jeap.doc.web.api.upload.docs;

import ch.admin.bit.jeap.doc.domain.custom.CustomPage;
import ch.admin.bit.jeap.doc.domain.custom.CustomSet;
import ch.admin.bit.jeap.doc.domain.custom.CustomSetKey;
import ch.admin.bit.jeap.doc.domain.port.CustomDocumentationRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationUploadRepository;
import ch.admin.bit.jeap.doc.domain.upload.DocumentationUpload;
import ch.admin.bit.jeap.doc.domain.upload.SourceFormat;
import ch.admin.bit.jeap.doc.domain.upload.SubjectKind;
import ch.admin.bit.jeap.doc.domain.upload.UploadState;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import ch.admin.bit.jeap.doc.web.api.upload.UploadPaths;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.COMPONENT;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.SYSTEM;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.bundle;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.componentDocs;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.uploadOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * What an upload leaves behind: a row in the database, an object in the storage, the set it made current, and
 * an answer naming them.
 * <p>
 * An integration test, because what is asserted is what the controller, the service, PostgreSQL and the
 * object storage make of one upload together: the bytes and their digest in the bucket, the promotion to
 * the current set, and the status read back. Each piece on its own is covered below this level.
 */
class DocumentationUploadIT extends DocServiceIntegrationTestBase {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private DocumentationUploadRepository uploads;

    @Autowired
    private CustomDocumentationRepository documentation;

    @Test
    void upload_thenRecordedAsPendingStoredUnderItsIdAndCurrent() throws Exception {
        UUID uploadId = UUID.randomUUID();
        byte[] bundle = bundle("# why we built this");

        MvcTestResult answer = mvc.perform(uploadOf(uploadId, componentDocs(), bundle).with(writeRole()));

        assertThat(answer).hasStatus(201);
        assertThat(answer).bodyJson().extractingPath("$.uploadId").isEqualTo(uploadId.toString());
        assertThat(answer).bodyJson().extractingPath("$.state").isEqualTo("PENDING");
        assertThat(answer).bodyJson().extractingPath("$.sizeInBytes").isEqualTo(bundle.length);
        assertThat(answer).bodyJson().extractingPath("$.id").isInstanceOf(Number.class);

        DocumentationUpload recorded = uploads.findByUploadId(uploadId).orElseThrow();
        assertThat(recorded.state()).isEqualTo(UploadState.PENDING);
        assertThat(recorded.objectKey())
                .isEqualTo("uploads/docs/%d/%d/bundle.zip".formatted(recorded.id(), recorded.attempt()));
        assertThat(recorded.descriptor().system()).isEqualTo(SYSTEM);
        assertThat(recorded.descriptor().component()).isEqualTo(COMPONENT);
        assertThat(recorded.subject().kind()).isEqualTo(SubjectKind.COMPONENT);
        assertThat(recorded.subject().site()).isEqualTo("default");
        assertThat(storedBundle(recorded.objectKey())).isEqualTo(bundle);
        // Recorded from the bytes that were stored, so it can be held against what the pipeline sent.
        assertThat(recorded.bundleSha256()).isEqualTo(sha256Of(bundle));

        CustomSet set = documentation.find(new CustomSetKey("default", SubjectKind.COMPONENT, SYSTEM, COMPONENT,
                SourceFormat.MARKDOWN, "arc42", null, null)).orElseThrow();
        assertThat(set.objectKey()).startsWith("current/docs/default/component/orders/foo-bar-scs/");
        assertThat(set.pages()).extracting(CustomPage::path).containsExactly("1-intro/why-we-built-this.md");
        assertThat(set.provenance().sourceRef()).isEqualTo("main");
        assertThat(set.provenance().uploadedAt()).isNotNull();

        MvcTestResult status = mvc.perform(get(UploadPaths.DOCS + "/{uploadId}", uploadId)
                .param("system", SYSTEM).with(writeRole()));

        assertThat(status).hasStatus(200);
        assertThat(status).bodyJson().extractingPath("$.state").isEqualTo("PENDING");
        assertThat(status).bodyJson().extractingPath("$.type").isEqualTo("component-docs");
        assertThat(status).bodyJson().extractingPath("$.component").isEqualTo(COMPONENT);
        assertThat(status).bodyJson().extractingPath("$.attempt").isEqualTo(1);
        assertThat(status).bodyJson().extractingPath("$.completedAt").isNotNull();
    }

    private static RequestPostProcessor writeRole() {
        return authentication(tokenWithRoles(uploadsRole(SYSTEM, "write")));
    }

    private static String sha256Of(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static byte[] storedBundle(String objectKey) {
        return S3_CLIENT.getObject(GetObjectRequest.builder().bucket(TEST_BUCKET_NAME).key(objectKey).build(),
                ResponseTransformer.toBytes()).asByteArray();
    }
}
