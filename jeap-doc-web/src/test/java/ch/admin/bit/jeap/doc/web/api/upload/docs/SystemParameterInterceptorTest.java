package ch.admin.bit.jeap.doc.web.api.upload.docs;

import ch.admin.bit.jeap.doc.domain.upload.InvalidUploadException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A system's documentation without its system is told so before the role check, which would have no system to
 * check and refuse it for the wrong reason. A static site's tree names no system, a missing type is the binding's
 * to report, and a read names its system or its site.
 */
class SystemParameterInterceptorTest {

    private final SystemParameterInterceptor interceptor = new SystemParameterInterceptor();

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "PUT,  system-docs,    orders",
            "PUT,  site-docs,      null",
            "PUT,  null,           null",
            "GET,  system-docs,    null",
            "POST, component-docs, orders"
    })
    void preHandle_whenTheSystemIsThereOrNotNeeded_thenTheRequestGoesOn(String method, String type,
                                                                       String system) {
        assertThat(interceptor.preHandle(request(method, type, system), new MockHttpServletResponse(),
                new Object())).isTrue();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "PUT,  system-docs,    null",
            "PUT,  library-docs,   ' '",
            "POST, component-docs, null"
    })
    void preHandle_whenASystemsDocumentationNamesNoSystem_thenMissing(String method, String type, String system) {
        assertThatThrownBy(() -> interceptor.preHandle(request(method, type, system),
                new MockHttpServletResponse(), new Object()))
                .isInstanceOfSatisfying(InvalidUploadException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(InvalidUploadException.Code.MISSING_PARAMETER);
                    assertThat(e.getMessage()).contains("system");
                });
    }

    private static MockHttpServletRequest request(String method, String type, String system) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/uploads/docs/x");
        if (type != null) {
            request.setParameter("type", type);
        }
        if (system != null) {
            request.setParameter("system", system);
        }
        return request;
    }
}
