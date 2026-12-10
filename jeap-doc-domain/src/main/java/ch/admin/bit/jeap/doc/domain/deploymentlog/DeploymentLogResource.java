package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;

/**
 * One resource of the Deployment Log Service's {@code /docs-api}, stored as it arrived.
 *
 * @param key         the system name or project key, null for a kind that is not keyed
 * @param etag        the {@code ETag} header verbatim, quotes and all
 * @param content     the body as it arrived
 * @param sizeInBytes the length of the content
 * @param importedAt  when it was stored
 */
public record DeploymentLogResource(DeploymentLogResourceKind kind, String key, String etag, byte[] content,
                                    long sizeInBytes, Instant importedAt) {

    public DeploymentLogResourceRef ref() {
        return new DeploymentLogResourceRef(kind, key, etag);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DeploymentLogResource resource
                && kind == resource.kind
                && Objects.equals(key, resource.key)
                && Objects.equals(etag, resource.etag)
                && Arrays.equals(content, resource.content)
                && sizeInBytes == resource.sizeInBytes
                && Objects.equals(importedAt, resource.importedAt);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, key, etag, Arrays.hashCode(content), sizeInBytes, importedAt);
    }

    @Override
    public String toString() {
        return "DeploymentLogResource[%d bytes]".formatted(sizeInBytes);
    }
}
