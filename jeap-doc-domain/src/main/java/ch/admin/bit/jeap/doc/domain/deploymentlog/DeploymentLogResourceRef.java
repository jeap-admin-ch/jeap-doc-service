package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.util.Locale;

/**
 * A resource without its content: what deciding which resources to fetch works on, so that it never reads a
 * stored body.
 *
 * @param key  the system name or project key, null for a kind that is not keyed
 * @param etag the entity tag, as the header carries it or as an index lists it
 */
public record DeploymentLogResourceRef(DeploymentLogResourceKind kind, String key, String etag) {

    /** Whether the upstream offers the same content as the one stored. */
    public boolean hasSameContentAs(DeploymentLogResourceRef stored) {
        return stored != null && EntityTags.same(etag, stored.etag());
    }

    /**
     * The identity the stored copy is found by. The key is folded, as the unique index of the table folds it: a
     * system is found by its name whatever its case.
     */
    public Identity identity() {
        return new Identity(kind, key == null ? "" : key.toLowerCase(Locale.ROOT));
    }

    /** The kind and the folded key, kept apart rather than joined into one string. */
    public record Identity(DeploymentLogResourceKind kind, String foldedKey) {
    }
}
