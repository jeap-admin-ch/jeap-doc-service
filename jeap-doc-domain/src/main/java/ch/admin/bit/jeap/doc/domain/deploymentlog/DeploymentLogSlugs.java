package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.Slugs;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The slugs of one list of names on the deployment site, unique within the list.
 * <p>
 * Names are taken in their natural order, ignoring case, so that the same names always get the same slugs. A
 * second name with the slug of an earlier one gets a numbered slug, {@code orders-2}: unlike the governance site,
 * the deployment site documents every system and component with a recorded deployment, so it cannot leave one
 * out. A name without a letter or digit gets {@code x}, numbered the same way. Names that differ only in case are
 * one name, as the Deployment Log Service compares them.
 */
public final class DeploymentLogSlugs {

    private static final String NO_SLUG = "x";

    private DeploymentLogSlugs() {
    }

    /**
     * @return the slug of every name, keyed by the name folded to lower case
     */
    public static Map<String, String> of(Collection<String> names) {
        Set<String> folded = new TreeSet<>();
        for (String name : names) {
            if (name != null && !name.isBlank()) {
                folded.add(keyOf(name));
            }
        }
        Set<String> taken = new HashSet<>();
        Map<String, String> slugs = new LinkedHashMap<>();
        for (String name : folded) {
            String base = slugOf(name);
            String slug = base;
            for (int number = 2; !taken.add(slug); number++) {
                slug = base + "-" + number;
            }
            slugs.put(name, slug);
        }
        return slugs;
    }

    /**
     * The slug of every system of the systems index: the segment of its pages below {@code /systems/} and the
     * name of its part. The site plan and the partition both take it from here, so the two cannot disagree.
     *
     * @return the slug of every system, keyed by its name folded to lower case
     */
    public static Map<String, String> ofSystems(DeploymentLogSystems index) {
        return of(index.systems().stream().map(DeploymentLogSystems.SystemEntry::name).toList());
    }

    /**
     * The slug of every Jira project of the Jira projects index: the segment of its pages below
     * {@code /changes/} and the name of its part, as for {@link #ofSystems}.
     *
     * @return the slug of every project, keyed by its key folded to lower case
     */
    public static Map<String, String> ofProjects(Collection<String> keys) {
        return of(keys);
    }

    /** The key a name is looked up by in a map {@link #of} made. */
    public static String keyOf(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }

    private static String slugOf(String name) {
        try {
            return Slugs.toSlug(name);
        } catch (IllegalArgumentException e) {
            return NO_SLUG;
        }
    }
}
