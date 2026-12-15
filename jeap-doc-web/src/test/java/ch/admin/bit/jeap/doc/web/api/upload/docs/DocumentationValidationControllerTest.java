package ch.admin.bit.jeap.doc.web.api.upload.docs;

import ch.admin.bit.jeap.doc.domain.upload.DocumentationType;
import ch.admin.bit.jeap.doc.domain.upload.InvalidUploadException;
import ch.admin.bit.jeap.doc.domain.upload.SiteUploadRules;
import ch.admin.bit.jeap.doc.domain.upload.validation.StructureReport;
import ch.admin.bit.jeap.doc.domain.upload.validation.StructureValidation;
import ch.admin.bit.jeap.doc.domain.upload.validation.FindingCode;
import ch.admin.bit.jeap.doc.domain.upload.validation.StructureFinding;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.ProblemDetail;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Which dry run asks for its site. The rules themselves are {@code SiteUploadRules}'; the instance every IT of this
 * module runs serves a default site, so that a system's dry run naming none is answered without one is shown here.
 */
class DocumentationValidationControllerTest {

    private final StructureValidation validation = mock(StructureValidation.class);
    private final PathTreeReader pathTreeReader = mock(PathTreeReader.class);
    private final SiteUploadRules siteUploadRules = mock(SiteUploadRules.class);
    private final DocumentationValidationController controller =
            new DocumentationValidationController(validation, pathTreeReader, siteUploadRules);

    /** A system's dry run named no site before sites took uploads, and an instance need not serve a default one. */
    @Test
    void validate_whenASystemsDocumentationNamesNoSite_thenNoSiteIsAskedFor() {
        when(pathTreeReader.read(any(MockHttpServletRequest.class), any())).thenReturn(List.of("1-intro/goals.md"));
        when(validation.validate(any(), any(), any())).thenReturn(
                new StructureReport("arc42", 1, 0, List.of(), List.of(), List.of(), List.of(), 0));

        var answer = controller.validate(null, "system-docs", "orders", null, null, "arc42", "markdown", null,
                null, new MockHttpServletRequest());

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.OK);
        verifyNoInteractions(siteUploadRules);
    }

    @Test
    void validate_whenASiteIsNamed_thenItHasToTakeTheTypeBeforeTheTreeIsRead() {
        doThrow(InvalidUploadException.invalidValue("type", "SYSTEM_DOCS", "SITE_DOCS"))
                .when(siteUploadRules).requireTheSiteTakes("handbook", DocumentationType.SYSTEM_DOCS);

        assertThatThrownBy(() -> controller.validate("handbook", "system-docs", "orders", null, null, "arc42",
                "markdown", null, null, new MockHttpServletRequest()))
                .isInstanceOf(InvalidUploadException.class);
        verifyNoInteractions(pathTreeReader, validation);
    }

    /**
     * The detail counts the problems, and the paths only where any were checked: an unknown template is refused
     * before a path is looked at, and "1 problem in 0 paths" reads like a bug to whoever sent forty-two.
     */
    @ParameterizedTest
    @CsvSource({
            "0, 1, 0, 1 problem.",
            "1, 1, 0, 1 problem in 1 path.",
            "3, 2, 1, 3 problems in 3 paths."
    })
    void validate_whenThereAreFindings_thenTheDetailCountsThem(int pathsChecked, int findings, int omitted,
                                                             String detail) {
        when(pathTreeReader.read(any(MockHttpServletRequest.class), any())).thenReturn(List.of("1-intro/x.md"));
        when(validation.validate(any(), any(), any())).thenReturn(new StructureReport("arc42", pathsChecked, 0,
                List.of(), List.of(), List.of(), Collections.nCopies(findings,
                new StructureFinding(FindingCode.UNKNOWN_TEMPLATE, null, "No such template.")), omitted));

        var answer = controller.validate(null, "system-docs", "orders", null, null, "arc24", "markdown", null,
                null, new MockHttpServletRequest());

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(answer.getBody()).isInstanceOfSatisfying(ProblemDetail.class,
                problem -> assertThat(problem.getDetail()).isEqualTo(detail));
    }
}
