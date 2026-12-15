package ch.admin.bit.jeap.doc.web.api.upload.docs;

import ch.admin.bit.jeap.doc.domain.upload.DocumentationSubject;
import ch.admin.bit.jeap.doc.domain.upload.DocumentationUpload;
import ch.admin.bit.jeap.doc.domain.upload.DocumentationUploadDescriptor;
import ch.admin.bit.jeap.doc.domain.upload.UploadReceipt;
import ch.admin.bit.jeap.doc.web.WebSliceTestBase;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.SYSTEM;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.bundle;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.systemDocs;
import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.uploadOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The upload endpoint's HTTP contract and who may call it.
 * <p>
 * A slice, not a unit test: the parameter interceptors, the binding of the request parameters, the exception
 * handler and {@code @PreAuthorize} only act on a request that goes through Spring MVC.
 */
class DocumentationUploadControllerWebTest extends WebSliceTestBase {

    @Test
    void upload_whenTheBundleIsStored_thenCreated() {
        UUID uploadId = UUID.randomUUID();
        when(uploadService.receive(eq(uploadId), any(), any(), anyLong()))
                .thenAnswer(call -> new UploadReceipt(received(uploadId, call.getArgument(1)), true));

        assertThat(mvc.perform(uploadOf(uploadId, systemDocs(), bundle("# Why"))
                .with(withRoles(uploadsRole(SYSTEM, "write")))))
                .hasStatus(201)
                .bodyJson().extractingPath("$.uploadId").isEqualTo(uploadId.toString());
    }

    @Test
    void upload_whenTheRoleIsForAnotherSystem_thenForbidden() {
        assertThat(mvc.perform(uploadOf(UUID.randomUUID(), systemDocs(), bundle("# Why"))
                .with(withRoles(uploadsRole("shipping", "write")))))
                .hasStatus(403);
        verifyNoInteractions(uploadService);
    }

    private static DocumentationUpload received(UUID uploadId, DocumentationUploadDescriptor descriptor) {
        return DocumentationUpload.received(uploadId, DocumentationSubject.of(descriptor), descriptor, NOW);
    }
}
