package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.nio.charset.StandardCharsets;

/**
 * Where a page of the deployment site is served, as a link written on another page.
 * <p>
 * Root-relative within the site, with no environment prefix: the site has none. Every segment is a slug, which
 * this class does not derive; it only joins the ones it is given.
 */
public final class DeploymentLogPaths {

    public static final String SYSTEMS_SEGMENT = "systems";
    public static final String HISTORY_SEGMENT = "history";
    public static final String COMPONENTS_SEGMENT = "components";
    public static final String STAGES_SEGMENT = "stages";
    public static final String CHANGES_SEGMENT = "changes";
    public static final String DETAILS_SEGMENT = "deployment";

    /** The query parameter of the details page that names the deployment. */
    public static final String DETAILS_PARAMETER = "id";

    private static final String SLASH = "/";
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private DeploymentLogPaths() {
    }

    public static String overview() {
        return SLASH;
    }

    public static String systems() {
        return SLASH + SYSTEMS_SEGMENT + SLASH;
    }

    public static String system(String systemSlug) {
        return systems() + systemSlug + SLASH;
    }

    public static String history(String systemSlug, String environmentSlug) {
        return system(systemSlug) + HISTORY_SEGMENT + SLASH + environmentSlug + SLASH;
    }

    public static String component(String systemSlug, String componentSlug) {
        return system(systemSlug) + COMPONENTS_SEGMENT + SLASH + componentSlug + SLASH;
    }

    public static String stages() {
        return SLASH + STAGES_SEGMENT + SLASH;
    }

    public static String stage(String environmentSlug) {
        return stages() + environmentSlug + SLASH;
    }

    public static String changes() {
        return SLASH + CHANGES_SEGMENT + SLASH;
    }

    public static String project(String projectSlug) {
        return changes() + projectSlug + SLASH;
    }

    public static String issue(String projectSlug, String issueSlug) {
        return project(projectSlug) + issueSlug + SLASH;
    }

    /** The one details page, without a deployment. */
    public static String details() {
        return SLASH + DETAILS_SEGMENT + SLASH;
    }

    /** The details page of one deployment: its identifier travels as a query value, percent-encoded. */
    public static String details(String externalId) {
        return details() + "?" + DETAILS_PARAMETER + "=" + encoded(externalId);
    }

    /**
     * A path of the site relative to its root, as the details read API hands it to the details page: without the
     * leading slash, so that the page resolves it against the base URL of the site it is on.
     */
    public static String relative(String path) {
        return path.startsWith(SLASH) ? path.substring(1) : path;
    }

    /**
     * Percent-encodes a value for a query: every byte of its UTF-8 form except the letters, the digits and
     * {@code -_.~}. Stricter than the browser's {@code encodeURIComponent}, which leaves {@code !*'()} as they are:
     * a parenthesis would end a Markdown link early. The browser decodes both alike.
     */
    static String encoded(String value) {
        StringBuilder encoded = new StringBuilder(value.length() + 16);
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "-_.~".indexOf(c) >= 0) {
                encoded.append((char) c);
            } else {
                encoded.append('%').append(HEX[c >> 4]).append(HEX[c & 0xf]);
            }
        }
        return encoded.toString();
    }
}
