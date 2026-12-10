package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.util.List;

/**
 * Every system of the Deployment Log Service, with its group, aliases and components, as its systems index lists
 * them.
 */
public record DeploymentLogSystems(List<SystemEntry> systems) {

    public DeploymentLogSystems {
        systems = systems == null ? List.of() : List.copyOf(systems);
    }

    public static DeploymentLogSystems none() {
        return new DeploymentLogSystems(List.of());
    }

    /**
     * @param group null for a system in no group
     */
    public record SystemEntry(String name, String group, List<String> aliases, List<ComponentEntry> components) {

        public SystemEntry {
            aliases = aliases == null ? List.of() : List.copyOf(aliases);
            components = components == null ? List.of() : List.copyOf(components);
        }
    }

    /**
     * @param active null where the Deployment Log Service did not say
     */
    public record ComponentEntry(String name, Boolean active) {
    }
}
