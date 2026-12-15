package ch.admin.bit.jeap.doc.objectstorage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import software.amazon.awssdk.services.s3.S3Client;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * The configuration errors the check refuses before it asks the object storage anything. Whether the bucket
 * itself is there is {@code DocStorageBucketAvailabilityCheckIT}.
 */
class DocStorageBucketAvailabilityCheckTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void afterPropertiesSet_whenBucketNotConfigured_thenFails(String bucket) {
        DocObjectStorageProperties properties = new DocObjectStorageProperties();
        properties.setBucket(bucket);

        DocStorageBucketAvailabilityCheck check = new DocStorageBucketAvailabilityCheck(mock(S3Client.class),
                properties);
        assertThatThrownBy(check::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("jeap.doc.storage.bucket");
    }

    /**
     * A thread pool of zero throws at the end of a build, once per poll, with a message naming neither the
     * property nor the service. Configuration errors fail the startup here.
     */
    @Test
    void afterPropertiesSet_whenNoFileMayBeWrittenAtATime_thenTheStartupFails() {
        DocObjectStorageProperties properties = new DocObjectStorageProperties();
        properties.setBucket("a-bucket");
        properties.setPublicationConcurrency(0);

        DocStorageBucketAvailabilityCheck check = new DocStorageBucketAvailabilityCheck(mock(S3Client.class),
                properties);
        assertThatThrownBy(check::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("jeap.doc.storage.publication-concurrency");
    }
}
