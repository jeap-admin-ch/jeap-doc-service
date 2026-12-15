package ch.admin.bit.jeap.doc.objectstorage;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Whether the configured bucket can be reached, asked of a real store. The configuration errors refused before
 * that are {@link DocStorageBucketAvailabilityCheckTest}.
 */
class DocStorageBucketAvailabilityCheckIT extends RustFsTestContainerBase {

    @Test
    void afterPropertiesSet_whenBucketExists_thenSucceeds() {
        assertThatCode(() -> checkFor(TEST_BUCKET_NAME).afterPropertiesSet())
                .doesNotThrowAnyException();
    }

    @Test
    void afterPropertiesSet_whenBucketDoesNotExist_thenFails() {
        DocStorageBucketAvailabilityCheck check = checkFor("no-such-bucket");
        assertThatThrownBy(check::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no-such-bucket");
    }

    private static DocStorageBucketAvailabilityCheck checkFor(String bucket) {
        DocObjectStorageProperties properties = new DocObjectStorageProperties();
        properties.setBucket(bucket);
        return new DocStorageBucketAvailabilityCheck(S3_CLIENT, properties);
    }
}
