package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Instant;
import java.util.List;

/**
 * What runs where, for one system: per component, the version deployed on each environment it runs on.
 */
public record DeploymentLogCurrentState(String system, List<Component> components) {

    public DeploymentLogCurrentState {
        components = components == null ? List.of() : List.copyOf(components);
    }

    /**
     * @param active       null where the Deployment Log Service did not say
     * @param environments only the environments the component runs on, in staging order
     */
    public record Component(String name, Boolean active, List<Cell> environments) {

        public Component {
            environments = environments == null ? List.of() : List.copyOf(environments);
        }
    }

    /**
     * @param drift null where the marking is one this service does not know
     */
    public record Cell(String environment, String version, Instant deployedAt, String externalId,
                       DeploymentLogDrift drift) {
    }
}
