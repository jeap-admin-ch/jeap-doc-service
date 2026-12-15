package ch.admin.bit.jeap.doc.web.api.upload.docs;

import ch.admin.bit.jeap.doc.domain.port.DocumentationUploadRepository;
import ch.admin.bit.jeap.doc.domain.upload.UploadState;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.SYSTEM;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.bundle;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.componentDocs;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.uploadOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * The upload is recorded <b>before</b> its bundle is read, and no transaction is open while it streams.
 * <p>
 * Both are invisible from the outside and easy to lose in a refactoring, so they are pinned here: the storage
 * looks into the database while it is being called, from a connection of its own. That it sees the upload at all
 * proves the row was committed; that it sees it as {@code UPLOADING} while the bundle is read proves it was
 * committed before. An integration test, because only real transactions against PostgreSQL show either.
 */
class UploadTransactionBoundaryIT extends DocServiceIntegrationTestBase {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private DocumentationUploadRepository uploads;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void upload_whileTheBundleIsRead_thenTheUploadIsAlreadyCommittedAsUploading() {
        UUID uploadId = UUID.randomUUID();
        AtomicReference<String> seenWhileReading = new AtomicReference<>();
        doAnswer(call -> {
            seenWhileReading.set(stateOf(uploadId));
            return call.callRealMethod();
        }).when(bundles).receive(any(), anyLong(), any());

        assertThat(mvc.perform(uploadOf(uploadId, componentDocs(), bundle("# a component"))
                .with(authentication(tokenWithRoles(uploadsRole(SYSTEM, "write"))))))
                .hasStatus(201);

        assertThat(seenWhileReading.get()).isEqualTo(UploadState.UPLOADING.name());
        assertThat(uploads.findByUploadId(uploadId).orElseThrow().state()).isEqualTo(UploadState.PENDING);
    }

    private String stateOf(UUID uploadId) {
        return jdbcTemplate.queryForObject("select state from documentation_upload where upload_id = ?",
                String.class, uploadId);
    }
}
