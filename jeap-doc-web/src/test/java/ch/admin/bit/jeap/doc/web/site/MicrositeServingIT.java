package ch.admin.bit.jeap.doc.web.site;

import ch.admin.bit.jeap.doc.web.DocServiceIntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * A microsite from the upload that published it to the bytes a reader's browser gets.
 * <p>
 * This is the whole path in one test: the doc workflow's {@code PUT}, the files unpacked into the bucket, and
 * every one of them served back under the microsite prefix - with the sandbox that contains it, the shim that
 * lets an application with an opaque origin start, and the uploaded bytes otherwise untouched. Only the real
 * context has the upload, the storage and the header filter together; the rules of each are
 * {@link MicrositeResponseTest}'s, {@link SiteHeadersTest}'s, {@link SitePathResolverTest}'s and
 * {@link SiteRequestHandlerTest}'s.
 */
class MicrositeServingIT extends DocServiceIntegrationTestBase {

    private static final String SYSTEM = "orders";
    private static final String COMPONENT = "foo-bar-scs";
    private static final String LOCATION = "5-building-block-view";
    private static final String TOPIC = "configuration-reference";

    /** Where the reader finds it: the subject, the template, and where the microsite is embedded. */
    private static final String PREFIX = "/microsites/" + SYSTEM + "/components/" + COMPONENT
                                         + "/arc42/" + LOCATION + "/" + TOPIC;

    private static final String PAGE = "<!doctype html><html><head><title>Configuration</title></head>"
                                       + "<body>Every property</body></html>";
    private static final String SCRIPT = "console.log('configuration')";

    @Autowired
    private MockMvcTester mvc;

    @BeforeEach
    void uploadTheMicrosite() {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("type", "component-docs");
        parameters.put("system", SYSTEM);
        parameters.put("component", COMPONENT);
        parameters.put("version", "1.4.0");
        parameters.put("template", "arc42");
        parameters.put("source-format", "html");
        parameters.put("location", LOCATION);
        parameters.put("topic", TOPIC);
        parameters.put("label", "Configuration Reference");
        parameters.put("source-repository", "ssh://git@example.ch/orders/orders-config.git");
        parameters.put("source-revision", "9a1c2f8");
        parameters.put("source-ref", "main");
        parameters.put("source-timestamp", "2026-08-21T09:12:00+02:00");

        var request = mvc.put().uri("/api/uploads/docs/{uploadId}", UUID.randomUUID())
                .contentType("application/zip")
                .content(bundle())
                .with(authentication(tokenWithRoles(uploadsRole(SYSTEM, "write"))));
        parameters.forEach(request::param);
        assertThat(request).hasStatus(201);
    }

    private static byte[] bundle() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            write(zip, "index.html", PAGE);
            write(zip, "assets/app.js", SCRIPT);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static void write(ZipOutputStream zip, String path, String content) throws IOException {
        ZipEntry entry = new ZipEntry(path);
        entry.setTime(0L);
        zip.putNextEntry(entry);
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    /**
     * The page carries the shim and is otherwise as uploaded; an asset is exactly the uploaded bytes, because a
     * script with a tag in it is a broken script. Both are sandboxed on the response and not only on the iframe,
     * so a file opened directly is as contained as a framed one - and a microsite is the only thing this service
     * answers cross-origin.
     */
    @Test
    void get_theFilesOfAnUploadedMicrosite_thenServedSandboxedAndOnlyThePageCarriesTheShim() {
        assertThat(mvc.get().uri(PREFIX + "/index.html"))
                .hasStatusOk()
                .hasContentTypeCompatibleWith("text/html")
                .hasHeader("Access-Control-Allow-Origin", "*")
                .hasHeader("Cross-Origin-Resource-Policy", "cross-origin")
                .satisfies(page -> assertThat(page.getResponse().getHeader("Content-Security-Policy"))
                        .startsWith("sandbox allow-scripts"))
                .bodyText().contains(MicrositeShim.MARKER, "<title>Configuration</title>",
                        "<body>Every property</body>");

        assertThat(mvc.get().uri(PREFIX + "/assets/app.js"))
                .hasStatusOk()
                .hasHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment")
                .satisfies(asset -> assertThat(asset.getResponse().getHeader("Content-Security-Policy"))
                        .startsWith("sandbox allow-scripts"))
                .bodyText().isEqualTo(SCRIPT);
    }
}
