package ch.admin.bit.jeap.doc.domain.deploymentlog;

/**
 * Compares entity tags of the Deployment Log Service.
 * <p>
 * The same tag reaches this service in two spellings: the {@code ETag} header carries it in quotes, the bodies
 * of the indexes and of a deployment list it without them. Both are compared by the opaque value between the
 * quotes. A weak tag is never sent by the Deployment Log Service; its prefix is dropped all the same, so that
 * one would not read as a change.
 */
public final class EntityTags {

    private EntityTags() {
    }

    /** Whether two tags name the same content. Null is never the same as anything, not even null. */
    public static boolean same(String one, String other) {
        if (one == null || other == null) {
            return false;
        }
        return opaque(one).equals(opaque(other));
    }

    /** The tag without a weak prefix and without its quotes. */
    public static String opaque(String tag) {
        String value = tag.strip();
        if (value.startsWith("W/")) {
            value = value.substring(2);
        }
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1);
        }
        return value;
    }
}
