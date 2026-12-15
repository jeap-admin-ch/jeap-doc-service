package ch.admin.bit.jeap.doc.objectstorage;

import ch.admin.bit.jeap.doc.domain.port.PartPublication;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * How the key of a published file is built. That publishing, reading and deleting agree on it against a real
 * store is {@code S3SitePublicationStorageIT}.
 */
class S3SitePublicationStorageTest {

    @TempDir
    private Path site;

    /** An instance may write the prefix with or without slashes around it; an object key wants neither. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {
            "/somewhere/else/,  somewhere/else/default/48/index.html",
            "somewhere/else,    somewhere/else/default/48/index.html",
            "' //somewhere// ', somewhere/default/48/index.html",
            "/,                 default/48/index.html",
            "none,              default/48/index.html"})
    void publish_thenTheConfiguredSitePrefixIsUsedWhateverItsSlashes(String sitePrefix, String expectedKey)
            throws IOException {
        Files.writeString(site.resolve("index.html"), "<h1>home</h1>");
        DocObjectStorageProperties properties = new DocObjectStorageProperties();
        properties.setBucket("a-bucket");
        properties.setSitePrefix(sitePrefix);
        S3Client s3 = mock(S3Client.class);

        new S3SitePublicationStorage(s3, properties).publish(new PartPublication("default/48", "default/shared"),
                site);

        ArgumentCaptor<PutObjectRequest> put = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(put.capture(), any(RequestBody.class));
        assertThat(put.getValue().key()).isEqualTo(expectedKey);
    }
}
