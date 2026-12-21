package ch.admin.bit.jeap.doc.markdown;

/**
 * What the live "last seen" line of a component page is asked for: the placeholder the generator writes, and
 * the site template's component reads, in place of the time itself.
 * <p>
 * It holds nothing but names, so an importer that sees a component again changes no page and no part's content
 * hash - the time is read when the page is shown. Written as a fenced block of JSON, like {@link ExcerptsEntry}.
 *
 * @param system      the system's name in the architecture model
 * @param environment the id of the environment tree the page is in
 * @param component   the component's name in the architecture model
 */
public record LastSeenEntry(String system, String environment, String component) {

    /** The language of the fence, which the site template's code block hands to its component. */
    public static final String LANGUAGE = "jeap-last-seen";

    String encoded() {
        return "{\"system\": " + ExcerptsEntry.string(system)
               + ", \"environment\": " + ExcerptsEntry.string(environment)
               + ", \"component\": " + ExcerptsEntry.string(component) + "}";
    }
}
