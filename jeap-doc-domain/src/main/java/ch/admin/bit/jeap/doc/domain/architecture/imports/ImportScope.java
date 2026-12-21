package ch.admin.bit.jeap.doc.domain.architecture.imports;

import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/**
 * Which documentation an import changed: nothing, the systems it names, or everything.
 * <p>
 * <b>Everything is the safe answer</b>, and every step that cannot tell gives it: a part whose content did not
 * move is not generated, so asking for too much costs a content pass and never a wrong page. Naming systems is
 * what saves that pass, and a step names them only where it knows exactly what it stored.
 *
 * @param wholeEnvironment whether the whole documentation of the environment may have changed
 * @param systems          the systems whose documentation changed, by name, ignoring case; empty for the whole
 */
public record ImportScope(boolean wholeEnvironment, Set<String> systems) {

    private static final ImportScope NOTHING = new ImportScope(false, Set.of());
    private static final ImportScope EVERYTHING = new ImportScope(true, Set.of());

    public ImportScope {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (!wholeEnvironment && systems != null) {
            systems.stream().filter(name -> name != null && !name.isBlank()).forEach(names::add);
        }
        systems = Collections.unmodifiableSet(names);
    }

    public static ImportScope nothing() {
        return NOTHING;
    }

    public static ImportScope everything() {
        return EVERYTHING;
    }

    public static ImportScope ofSystems(Collection<String> systems) {
        return new ImportScope(false, Set.copyOf(systems.stream().filter(name -> name != null).toList()));
    }

    /** Whether nothing of the documentation changed. */
    public boolean isEmpty() {
        return !wholeEnvironment && systems.isEmpty();
    }

    /** What both changed together. */
    public ImportScope and(ImportScope other) {
        if (wholeEnvironment || other.wholeEnvironment) {
            return EVERYTHING;
        }
        Set<String> both = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        both.addAll(systems);
        both.addAll(other.systems);
        return new ImportScope(false, both);
    }
}
