package ch.admin.bit.jeap.doc.domain.architecture.imports;

import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedComponent;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedMessage;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem;
import ch.admin.bit.jeap.doc.domain.architecture.MessageContract;
import ch.admin.bit.jeap.doc.domain.architecture.SystemRelation;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Which systems' documentation two landscapes of one environment differ in.
 * <p>
 * A system <b>changed</b> when what its documentation is made of changed: its own fields, its components,
 * relations or messages. When a component was last seen does not count, because the pages read it live.
 * <p>
 * Its <b>neighbors</b> are documented with it, since their pages name it: the other ends of each relation and
 * each message contract it takes part in, in the old landscape and in the new one. The shell is not decided
 * here; the build trigger always asks for it.
 *
 * @param changed  the systems that changed, were added or were removed, by name
 * @param affected the changed systems and their neighbors, by name
 */
record LandscapeChanges(Set<String> changed, Set<String> affected) {

    static LandscapeChanges between(ArchitectureModel before, ArchitectureModel after) {
        Map<String, String> was = documentationOf(before);
        Map<String, String> is = documentationOf(after);
        Set<String> changed = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        was.forEach((name, documentation) -> {
            if (!documentation.equals(is.get(name))) {
                changed.add(name);
            }
        });
        is.forEach((name, documentation) -> {
            if (!was.containsKey(name)) {
                changed.add(name);
            }
        });
        Set<String> affected = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        affected.addAll(changed);
        if (!changed.isEmpty()) {
            addNeighbors(before, changed, affected);
            addNeighbors(after, changed, affected);
        }
        return new LandscapeChanges(Set.copyOf(changed), Set.copyOf(affected));
    }

    /** Whether only when components were last seen moved. */
    boolean isEmpty() {
        return changed.isEmpty();
    }

    /** Each system's documentation, by name ignoring case, in the form two runs compare it in. */
    private static Map<String, String> documentationOf(ArchitectureModel model) {
        Map<String, String> documentation = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (DocumentedSystem system : model.systems()) {
            documentation.put(system.name(), system.withComponents(system.components().stream()
                    .map(DocumentedComponent::unseen).toList()).toString());
        }
        return documentation;
    }

    /** Adds the systems each relation or contract of a changed system connects it with. */
    private static void addNeighbors(ArchitectureModel model, Set<String> changed, Set<String> affected) {
        for (DocumentedSystem system : model.systems()) {
            for (SystemRelation relation : system.relations()) {
                addIfAnyChanged(changed, affected, ends -> {
                    ends.accept(system.name());
                    ends.accept(systemOf(model, relation.consumerSystem(), relation.consumer()));
                    ends.accept(systemOf(model, relation.providerSystem(), relation.provider()));
                });
            }
            for (DocumentedMessage message : system.messages()) {
                addIfAnyChanged(changed, affected, ends -> {
                    ends.accept(system.name());
                    for (MessageContract contract : message.contracts()) {
                        ends.accept(systemOf(model, contract.system(), contract.component()));
                    }
                });
            }
        }
    }

    private static void addIfAnyChanged(Set<String> changed, Set<String> affected,
                                        Consumer<Consumer<String>> endsOf) {
        Set<String> ends = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        endsOf.accept(name -> {
            if (name != null && !name.isBlank()) {
                ends.add(name);
            }
        });
        if (ends.stream().anyMatch(changed::contains)) {
            affected.addAll(ends);
        }
    }

    /** The named system, or the system of the component when the export did not name it. */
    private static String systemOf(ArchitectureModel model, String system, String component) {
        if (system != null && !system.isBlank()) {
            return model.systemNamed(system).map(DocumentedSystem::name).orElse(system);
        }
        return component == null ? null : model.systemOf(component).map(DocumentedSystem::name).orElse(null);
    }

    /** The names, sorted, for a log line. */
    static String listed(Set<String> names) {
        return names.stream().sorted(String.CASE_INSENSITIVE_ORDER).collect(Collectors.joining(", "));
    }
}
