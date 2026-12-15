package ch.admin.bit.jeap.doc.web.api.upload;

import ch.admin.bit.jeap.doc.domain.upload.InvalidUploadException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A parameter an endpoint does not know is a typo, and is reported as one before anything is bound. Where it is
 * registered is the web slices' business.
 */
class UploadParameterInterceptorTest {

    private final UploadParameterInterceptor interceptor =
            new UploadParameterInterceptor(List.of("system", "source-format"), InvalidUploadException::unknown);

    @Test
    void preHandle_whenEveryParameterIsKnown_thenTheRequestGoesOn() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("system", "orders");

        assertThat(interceptor.preHandle(request, new MockHttpServletResponse(), new Object())).isTrue();
    }

    @Test
    void preHandle_whenAParameterIsUnknown_thenItIsNamedWithTheKnownOnes() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("system", "orders");
        request.setParameter("sourceFormat", "markdown");

        assertThatThrownBy(() -> interceptor.preHandle(request, new MockHttpServletResponse(), new Object()))
                .isInstanceOfSatisfying(InvalidUploadException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(InvalidUploadException.Code.UNKNOWN_PARAMETER);
                    assertThat(e.getMessage()).contains("sourceFormat").contains("system, source-format");
                });
    }
}
