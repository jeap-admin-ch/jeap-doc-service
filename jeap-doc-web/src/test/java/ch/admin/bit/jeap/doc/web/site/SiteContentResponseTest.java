package ch.admin.bit.jeap.doc.web.site;

import ch.admin.bit.jeap.doc.domain.port.StoredObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * How one file of a published site is written to the reader: how long it may be kept, and when it is not sent
 * again. Which file that is, is {@link SiteRequestHandler}'s question.
 */
class SiteContentResponseTest {

    private static final String PAGE = "<html><body>Documentation</body></html>";
    private static final String STORED_TAG = "\"abc123\"";

    /**
     * The generator writes content-hashed names under {@code assets/}, so the same URL never means two things
     * there; everything else is replaced by the next build under the same URL.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "assets/js/main.abc123.js | public, max-age=31536000, immutable",
            "index.html               | no-cache",
            "dev/systems/index.html   | no-cache",
            "img/assets/logo.svg      | no-cache"})
    void write_thenOnlyAHashedAssetMayBeKeptForGood(String file, String cacheControl) throws IOException {
        MockHttpServletResponse response = write(new TrackedObject(PAGE, STORED_TAG), file, HttpStatus.OK,
                get());

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo(cacheControl);
    }

    @Test
    void write_thenTheFileWithAWeakTagItsTypeAndItsLength() throws IOException {
        MockHttpServletResponse response = write(new TrackedObject(PAGE, STORED_TAG), "index.html", HttpStatus.OK,
                get());

        assertThat(response.getHeader(HttpHeaders.ETAG)).isEqualTo("W/\"abc123\"");
        assertThat(response.getContentType()).startsWith("text/html");
        assertThat(response.getContentLengthLong()).isEqualTo(PAGE.length());
        assertThat(response.getContentAsString()).isEqualTo(PAGE);
    }

    /**
     * Everything but the hashed assets revalidates on every request, so answering that with the whole document
     * again would be most of the traffic this serves. The object holds a connection to the storage, which has to
     * be closed even though nothing of it is sent.
     */
    @Test
    void write_whenTheReaderHoldsThisVersion_thenNotModifiedWithoutABodyAndTheStorageConnectionIsClosed()
            throws IOException {
        TrackedObject object = new TrackedObject(PAGE, STORED_TAG);
        MockHttpServletRequest request = get();
        request.addHeader(HttpHeaders.IF_NONE_MATCH, "W/\"abc123\"");

        MockHttpServletResponse response = write(object, "index.html", HttpStatus.OK, request);

        assertThat(response.getStatus()).isEqualTo(304);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader(HttpHeaders.ETAG)).isEqualTo("W/\"abc123\"");
        assertThat(object.content.read).isFalse();
        assertThat(object.content.closed).isTrue();
    }

    /** The site's not-found page is the answer to a wrong URL, not a version of it the reader may hold. */
    @Test
    void write_whenTheStatusIsNotOk_thenTheBodyIsSentWhateverTheReaderHolds() throws IOException {
        MockHttpServletRequest request = get();
        request.addHeader(HttpHeaders.IF_NONE_MATCH, "*");

        MockHttpServletResponse response = write(new TrackedObject(PAGE, STORED_TAG), SitePath.NOT_FOUND,
                HttpStatus.NOT_FOUND, request);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).isEqualTo(PAGE);
    }

    /** Without a tag there is nothing to compare, so the document is sent. */
    @Test
    void write_whenTheStorageHasNoTag_thenNoTagAndTheDocumentIsSent() throws IOException {
        MockHttpServletRequest request = get();
        request.addHeader(HttpHeaders.IF_NONE_MATCH, "*");

        MockHttpServletResponse response = write(new TrackedObject(PAGE, null), "index.html", HttpStatus.OK,
                request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader(HttpHeaders.ETAG)).isNull();
        assertThat(response.getContentAsString()).isEqualTo(PAGE);
    }

    /**
     * A HEAD is asked exactly to avoid the body, and the container would discard it only after every byte had
     * crossed the network from the storage - which only a unit can see.
     */
    @Test
    void write_whenHead_thenTheHeadersWithoutReadingTheBody() throws IOException {
        TrackedObject object = new TrackedObject(PAGE, STORED_TAG);

        MockHttpServletResponse response = write(object, "index.html", HttpStatus.OK,
                new MockHttpServletRequest("HEAD", "/"));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader(HttpHeaders.ETAG)).isEqualTo("W/\"abc123\"");
        assertThat(response.getContentLengthLong()).isEqualTo(PAGE.length());
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(object.content.read).isFalse();
        assertThat(object.content.closed).isTrue();
    }

    private static MockHttpServletRequest get() {
        return new MockHttpServletRequest("GET", "/");
    }

    private static MockHttpServletResponse write(TrackedObject object, String file, HttpStatus status,
                                                 MockHttpServletRequest request) throws IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        SiteContentResponse.write(object.stored, file, status, request, response);
        return response;
    }

    /** A stored object whose content says whether it was read and whether it was closed. */
    private static final class TrackedObject {

        private final TrackedStream content;
        private final StoredObject stored;

        private TrackedObject(String body, String entityTag) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            content = new TrackedStream(bytes);
            stored = new StoredObject(content, bytes.length, entityTag, "text/html;charset=UTF-8");
        }
    }

    private static final class TrackedStream extends ByteArrayInputStream {

        private boolean read;
        private boolean closed;

        private TrackedStream(byte[] bytes) {
            super(bytes);
        }

        @Override
        public synchronized int read() {
            read = true;
            return super.read();
        }

        @Override
        public synchronized int read(byte[] buffer, int offset, int length) {
            read = true;
            return super.read(buffer, offset, length);
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }
}
