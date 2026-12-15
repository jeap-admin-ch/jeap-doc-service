package ch.admin.bit.jeap.doc.web.api.upload.docs;

import ch.admin.bit.jeap.doc.domain.port.DocumentationUploadRepository;
import ch.admin.bit.jeap.doc.domain.upload.DocumentationUpload;
import ch.admin.bit.jeap.doc.domain.upload.UploadState;
import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import ch.admin.bit.jeap.doc.web.TestJwks;
import ch.admin.bit.jeap.doc.web.api.upload.UploadPaths;
import ch.admin.bit.jeap.security.resource.token.JeapAuthenticationContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static ch.admin.bit.jeap.doc.web.api.upload.docs.DocumentationUploads.SYSTEM;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A request that announces more than it sends, over a real socket and through the service's own security.
 * <p>
 * An integration test, because MockMvc derives the content length from the content it is given and cannot
 * contradict it, and because only a real Tomcat notices the connection ending early. It is also the one test
 * here whose token the service checks for real: signed with the jEAP test key, whose key set the shared
 * base serves. That an upload without an announced size is refused is the upload slice's.
 */
class UploadContentLengthIT extends DocServiceIntegrationTestBase {

    @LocalServerPort
    private int port;

    @Value("${jeap.security.oauth2.resourceserver.authorization-server.issuer}")
    private String issuer;

    @Autowired
    private DocumentationUploadRepository uploads;

    /**
     * The upload announces more than it sends and then stops. Nothing may be published under that upload id, and
     * the caller has to be told what is wrong with its request rather than that the service failed - which is
     * what the whole chain from the storage through the domain to the problem document is for.
     */
    @Test
    void upload_whenTheBodyIsShorterThanAnnounced_thenRejectedAndRecordedAsTheCallersMistake() throws Exception {
        byte[] bundle = DocumentationUploads.bundle("# a component");
        UUID uploadId = UUID.randomUUID();

        String response = sendTruncated(uploadId, bundle, bundle.length + 512);

        // The request is rejected - by the servlet container, which notices the connection ending before the
        // announced length and answers with its own 400, so this answer carries no problem document.
        assertThat(response).startsWith("HTTP/1.1 400");
        // What the service does with it is the part that matters: the upload is recorded as failed, for the
        // reason it actually has, and nothing is published under it.
        DocumentationUpload recorded = uploads.findByUploadId(uploadId).orElseThrow();
        assertThat(recorded.state()).isEqualTo(UploadState.FAILED);
        assertThat(recorded.failureReason()).contains("Content-Length announced");
        assertThat(recorded.objectKey()).isNull();
    }

    /**
     * Sent over a bare socket: an HTTP client would refuse to send fewer bytes than it announced, and that is
     * exactly the request under test here. The output side is closed after the short body, which is what tells
     * the service that nothing more is coming.
     */
    private String sendTruncated(UUID uploadId, byte[] body, int announcedLength) throws IOException {
        try (Socket socket = new Socket("localhost", port)) {
            OutputStream out = socket.getOutputStream();
            out.write(("PUT " + UploadPaths.DOCS + "/" + uploadId + query() + " HTTP/1.1\r\n"
                       + "Host: localhost:" + port + "\r\n"
                       + "Authorization: Bearer " + token() + "\r\n"
                       + "Content-Type: application/zip\r\n"
                       + "Content-Length: " + announcedLength + "\r\n"
                       + "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.write(body);
            out.flush();
            socket.shutdownOutput();
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String query() {
        StringBuilder query = new StringBuilder();
        DocumentationUploads.componentDocs().forEach((name, value) ->
                query.append(query.isEmpty() ? "?" : "&")
                        .append(URLEncoder.encode(name, StandardCharsets.UTF_8))
                        .append("=")
                        .append(URLEncoder.encode(value, StandardCharsets.UTF_8)));
        return query.toString();
    }

    private String token() {
        return TestJwks.tokens().createValidForFixedLongPeriodBuilder("doc-pipeline", JeapAuthenticationContext.SYS)
                .withIssuer(issuer)
                .withUserRoles(uploadsRole(SYSTEM, "write").toString())
                .build().serialize();
    }
}
