package ch.admin.bit.jeap.doc.web.api.upload.docs;

import ch.admin.bit.jeap.doc.domain.port.DocumentationUploadRepository;
import ch.admin.bit.jeap.doc.domain.upload.DocumentationUpload;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;

import java.util.Map;
import java.util.UUID;

import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.SYSTEM;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.bundle;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.componentDocs;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.uploadOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * The upload id is the idempotency key of the API: a repetition of an upload that got through is a replay.
 * <p>
 * An integration test, because a repetition is only a replay if the descriptor PostgreSQL gives back, with
 * its timestamps cut to the precision it keeps, equals the one the request carries - which only a real
 * round trip shows. The other cases of a repetition are decided by {@code DocumentationUploadService} and
 * by the claim in the database, and are tested there.
 */
class UploadIdempotencyIT extends DocServiceIntegrationTestBase {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private DocumentationUploadRepository uploads;

    /**
     * The pipeline repeated an upload that got through - the answer is the one of the attempt that stored it,
     * and what lies in the storage stays what that attempt uploaded, even though this request carries other
     * bytes. Its timestamps are precise to the nanosecond, as some pipelines send them.
     */
    @Test
    void upload_whenTheUploadIsAlreadyStored_thenReplayedWithoutWritingAnything() {
        UUID uploadId = UUID.randomUUID();
        Map<String, String> preciseToTheNanosecond = componentDocs();
        preciseToTheNanosecond.put("source-timestamp", "2026-08-21T09:12:00.123456789+02:00");
        preciseToTheNanosecond.put("generated-at", "2026-08-21T09:15:00.987654321+02:00");
        byte[] stored = bundle("the bundle that got through");
        assertThat(mvc.perform(uploadOf(uploadId, preciseToTheNanosecond, stored).with(writeRole())))
                .hasStatus(201);
        DocumentationUpload first = uploads.findByUploadId(uploadId).orElseThrow();

        MvcTestResult replay = mvc.perform(uploadOf(uploadId, preciseToTheNanosecond, bundle("other bytes"))
                .with(writeRole()));

        assertThat(replay).describedAs("nothing was created by this request").hasStatus(200);
        assertThat(replay).bodyJson().extractingPath("$.id").convertTo(Long.class).isEqualTo(first.id());
        assertThat(replay).bodyJson().extractingPath("$.state").isEqualTo("PENDING");
        assertThat(replay).bodyJson().extractingPath("$.sizeInBytes").isEqualTo(stored.length);
        DocumentationUpload afterwards = uploads.findByUploadId(uploadId).orElseThrow();
        assertThat(afterwards.attempt()).isEqualTo(first.attempt());
        assertThat(afterwards.receivedAt()).isEqualTo(first.receivedAt());
        assertThat(storedBundle(first.objectKey())).isEqualTo(stored);
    }

    private static RequestPostProcessor writeRole() {
        return authentication(tokenWithRoles(uploadsRole(SYSTEM, "write")));
    }

    private static byte[] storedBundle(String objectKey) {
        return S3_CLIENT.getObject(GetObjectRequest.builder().bucket(TEST_BUCKET_NAME).key(objectKey).build(),
                ResponseTransformer.toBytes()).asByteArray();
    }
}
