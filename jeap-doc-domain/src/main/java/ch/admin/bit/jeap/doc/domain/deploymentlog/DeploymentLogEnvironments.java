package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The environments of the Deployment Log Service, in staging order, and the stages its version flows run between.
 *
 * @param versionFlowStart the stage a version's latency is counted from, null where version flows are disabled
 * @param versionFlowEnd   the stage it is counted to, null where version flows are disabled
 */
public record DeploymentLogEnvironments(List<Environment> environments, String versionFlowStart,
                                        String versionFlowEnd) {

    public DeploymentLogEnvironments {
        environments = environments == null ? List.of() : environments.stream()
                .sorted(Comparator.comparingInt(Environment::stagingOrder).thenComparing(Environment::name))
                .toList();
    }

    public static DeploymentLogEnvironments none() {
        return new DeploymentLogEnvironments(List.of(), null, null);
    }

    /** The environment of this name, ignoring case. */
    public Optional<Environment> named(String name) {
        return environments.stream().filter(environment -> environment.name().equalsIgnoreCase(name)).findFirst();
    }

    /** One environment. A development environment is left out of the drift comparison. */
    public record Environment(String name, int stagingOrder, boolean development, boolean productive) {
    }
}
