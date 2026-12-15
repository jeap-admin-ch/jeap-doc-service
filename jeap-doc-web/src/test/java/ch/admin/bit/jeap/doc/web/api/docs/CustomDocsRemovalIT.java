package ch.admin.bit.jeap.doc.web.api.docs;

import ch.admin.bit.jeap.doc.domain.BuildRequest;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.custom.CustomPage;
import ch.admin.bit.jeap.doc.domain.custom.CustomProvenance;
import ch.admin.bit.jeap.doc.domain.custom.CustomSet;
import ch.admin.bit.jeap.doc.domain.custom.CustomSetKey;
import ch.admin.bit.jeap.doc.domain.port.CustomDocumentationRepository;
import ch.admin.bit.jeap.doc.domain.port.DocumentationBuildRequestRepository;
import ch.admin.bit.jeap.doc.domain.upload.SourceFormat;
import ch.admin.bit.jeap.doc.domain.upload.SubjectKind;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;

/**
 * Removing the documentation a team uploaded.
 * <p>
 * An integration test, because a real DELETE commits the removal of the set and the request for a build in
 * PostgreSQL, through the controller, the domain service and the adapters: the one happy path of the
 * removal flow. The parameters, the roles and the answers are {@code CustomDocsAdminControllerWebTest}'s, the
 * cases of the removal {@code CustomDocumentationRemovalTest}'s, and what the repository removes
 * {@code CustomDocumentationRepositoryAdapterIT}'s.
 */
class CustomDocsRemovalIT extends DocServiceIntegrationTestBase {

    /** Its own system, because this class removes what it wrote and shares a database with every other. */
    private static final String SYSTEM = "removal-system";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private CustomDocumentationRepository documentation;

    @Autowired
    private DocumentationBuildRequestRepository requests;

    @Test
    void removeSet_thenTheSetAndItsPagesAreGoneAndABuildIsAskedFor() {
        CustomSetKey removed = key(SubjectKind.SYSTEM, null);
        CustomSetKey kept = key(SubjectKind.COMPONENT, "removal-component");
        given(removed, 1);
        given(kept, 2);

        MvcTestResult answer = mvc.perform(delete(DocsPaths.SETS)
                .param("type", "system-docs")
                .param("system", SYSTEM)
                .param("template", "arc42")
                .param("source-format", "markdown")
                .with(authentication(tokenWithRoles(uploadsRole(SYSTEM, "write")))));

        assertThat(answer).hasStatus(200);
        assertThat(answer).bodyJson().extractingPath("$.setsRemoved").isEqualTo(1);
        assertThat(answer).bodyJson().extractingPath("$.buildAsked").isEqualTo(true);
        assertThat(documentation.find(removed)).isEmpty();
        assertThat(documentation.find(kept)).isPresent();
        assertThat(requests.pending()).extracting(BuildRequest::part).extracting(PartKey::part)
                .describedAs("nothing takes a page off a published part, so a build of the system that is still "
                             + "documented has to be asked for")
                .contains("system-" + SYSTEM);
    }

    private static CustomSetKey key(SubjectKind kind, String name) {
        return new CustomSetKey("default", kind, SYSTEM, name, SourceFormat.MARKDOWN, "arc42", null, null);
    }

    private void given(CustomSetKey key, long revision) {
        documentation.replace(new CustomSet(null, key, null, revision,
                "current/docs/removal/%d/bundle.zip".formatted(revision), "abc", 10,
                new CustomProvenance("docs", "main", "cafe", Instant.EPOCH, null, Instant.EPOCH),
                List.of(new CustomPage("1-intro", "goals.md", "Goals", 1, false))));
    }
}
