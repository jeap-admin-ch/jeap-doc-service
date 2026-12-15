package ch.admin.bit.jeap.doc.objectstorage;

import ch.admin.bit.jeap.doc.domain.port.BundleLimits;
import ch.admin.bit.jeap.doc.domain.port.UploadedBundles;
import ch.admin.bit.jeap.doc.domain.upload.InvalidUploadException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import software.amazon.awssdk.services.s3.S3Client;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * How the key of an uploaded bundle is built, and that a bundle that is not received leaves no file behind.
 * That it is stored under that key is {@code DocumentationBundleStorageIT}.
 */
class S3DocumentationBundleStorageTest {

    /** An instance may write the prefix with or without slashes around it; an object key wants neither. */
    @ParameterizedTest
    @ValueSource(strings = {"/incoming/", "incoming", "//incoming//"})
    void store_thenTheConfiguredPrefixIsUsedWhateverItsSlashes(String prefix) throws IOException {
        DocObjectStorageProperties properties = new DocObjectStorageProperties();
        properties.setBucket("a-bucket");
        properties.setUploadPrefix(prefix);
        S3DocumentationBundleStorage storage = new S3DocumentationBundleStorage(mock(S3Client.class), properties);
        byte[] bundle = archive();

        try (UploadedBundles.ReceivedBundle received = storage.receive(new ByteArrayInputStream(bundle),
                bundle.length, new BundleLimits(10, 1024 * 1024))) {
            assertThat(storage.store(43, 1, received).objectKey()).isEqualTo("incoming/docs/43/1/bundle.zip");
        }
    }

    @Test
    void receive_whenTheArchiveIsRefused_thenTheSpooledFileIsDeletedAndTheRefusalThrown(@TempDir Path spoolDirectory)
            throws IOException {
        S3DocumentationBundleStorage storage = storageSpoolingTo(spoolDirectory);
        byte[] bundle = archive();

        assertThatThrownBy(() -> storage.receive(new ByteArrayInputStream(bundle), bundle.length,
                new BundleLimits(0, 1024 * 1024)))
                .isInstanceOf(InvalidUploadException.class)
                .hasFieldOrPropertyWithValue("code", InvalidUploadException.Code.TOO_MANY_PATHS);
        assertThat(spoolDirectory).isEmptyDirectory();
    }

    @Test
    void receive_whenReadingTheBundleFails_thenTheSpooledFileIsDeletedAndTheFailureThrown(
            @TempDir Path spoolDirectory) {
        S3DocumentationBundleStorage storage = storageSpoolingTo(spoolDirectory);
        IllegalStateException failure = new IllegalStateException("the request was cancelled");
        InputStream failing = new InputStream() {
            @Override
            public int read() {
                throw failure;
            }
        };

        assertThatThrownBy(() -> storage.receive(failing, 4096, new BundleLimits(10, 1024 * 1024)))
                .isSameAs(failure);
        assertThat(spoolDirectory).isEmptyDirectory();
    }

    private static S3DocumentationBundleStorage storageSpoolingTo(Path spoolDirectory) {
        DocObjectStorageProperties properties = new DocObjectStorageProperties();
        properties.setBucket("a-bucket");
        properties.setSpoolDirectory(spoolDirectory);
        return new S3DocumentationBundleStorage(mock(S3Client.class), properties);
    }

    private static byte[] archive() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("1-intro/goals.md"));
            zip.write("# goals".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }
}
