package ch.admin.bit.jeap.doc.web.api.upload.docs;

import ch.admin.bit.jeap.doc.domain.custom.CustomSet;
import ch.admin.bit.jeap.doc.domain.custom.CustomSetKey;
import ch.admin.bit.jeap.doc.domain.port.CustomDocumentationRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationUploadRepository;
import ch.admin.bit.jeap.doc.domain.upload.DocumentationUpload;
import ch.admin.bit.jeap.doc.domain.upload.SourceFormat;
import ch.admin.bit.jeap.doc.domain.upload.SubjectKind;
import ch.admin.bit.jeap.doc.domain.upload.UploadState;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.systemDocs;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.uploadOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * A set that would not be published is refused before anything is stored, and the upload can be retried.
 * <p>
 * An integration test, because the refusal commits a failed row with no object, and the retry reads its
 * descriptor back from PostgreSQL and claims that row again: a commit and a read-back across the layers,
 * which mocks cannot show. Which sets are refused is {@code StructureValidationTest}'s and
 * {@code OrderValidationTest}'s; how a refusal is answered is the upload slice's.
 */
class UploadValidationEnforcementIT extends DocServiceIntegrationTestBase {

    /** Its own system, so that the set found afterwards can only be the retry's. */
    private static final String RETRYING_SYSTEM = "retrying-system";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private DocumentationUploadRepository uploads;

    @Autowired
    private CustomDocumentationRepository documentation;

    /**
     * The point of refusing before storing: there is nothing to undo. No object, no set, and an upload a retry
     * can take over once the set is fixed - the one path that runs through the same-upload check and a claim
     * on a row that is FAILED.
     */
    @Test
    void upload_afterARefusal_canBeRetriedUnderTheSameId() {
        UUID uploadId = UUID.randomUUID();

        MvcTestResult refusal = upload(uploadId, bundleOf("13-appendix/extra.md"));

        assertThat(refusal).hasStatus(422);
        assertThat(refusal).bodyJson().extractingPath("$.code").isEqualTo("STRUCTURE_INVALID");
        assertThat(refusal).bodyJson().extractingPath("$.findings[0].code").isEqualTo("UNKNOWN_CHAPTER");
        DocumentationUpload refused = uploads.findByUploadId(uploadId).orElseThrow();
        assertThat(refused.state()).isEqualTo(UploadState.FAILED);
        assertThat(refused.objectKey()).describedAs("nothing was stored").isNull();
        assertThat(markdownSetOf(RETRYING_SYSTEM)).isEmpty();

        byte[] corrected = bundleOf("1-intro/goals.md");
        assertThat(upload(uploadId, corrected)).hasStatus(201);

        DocumentationUpload retried = uploads.findByUploadId(uploadId).orElseThrow();
        assertThat(retried.state()).isEqualTo(UploadState.PENDING);
        assertThat(retried.failureReason()).isNull();
        assertThat(storedBundle(retried.objectKey())).isEqualTo(corrected);
        assertThat(markdownSetOf(RETRYING_SYSTEM))
                .describedAs("and the corrected set is what is published")
                .isPresent();
    }

    private MvcTestResult upload(UUID uploadId, byte[] bundle) {
        Map<String, String> parameters = systemDocs();
        parameters.put("system", RETRYING_SYSTEM);
        return mvc.perform(uploadOf(uploadId, parameters, bundle)
                .with(authentication(tokenWithRoles(uploadsRole(RETRYING_SYSTEM, "write")))));
    }

    private Optional<CustomSet> markdownSetOf(String system) {
        return documentation.find(new CustomSetKey("default", SubjectKind.SYSTEM, system, null,
                SourceFormat.MARKDOWN, "arc42", null, null));
    }

    private static byte[] bundleOf(String path) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            ZipEntry entry = new ZipEntry(path);
            entry.setTime(0L);
            zip.putNextEntry(entry);
            zip.write("# a page".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static byte[] storedBundle(String objectKey) {
        return S3_CLIENT.getObject(GetObjectRequest.builder().bucket(TEST_BUCKET_NAME).key(objectKey).build(),
                ResponseTransformer.toBytes()).asByteArray();
    }
}
