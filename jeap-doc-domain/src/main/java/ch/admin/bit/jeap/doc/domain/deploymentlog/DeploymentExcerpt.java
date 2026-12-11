package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * What the deployment excerpt on a system's and a component's architecture page shows: per component, the
 * version that runs on each environment and its latest deployments - read from what the deployment-log import
 * stored, never from the Deployment Log Service.
 * <p>
 * Every link is a path below the context path of the service, into the deployment site, and is null where the
 * site has no such page. Every time carries the offset of this service's time zone, as the generated pages print
 * it.
 *
 * @param components the requested components the deployment data knows, sorted by name
 */
public record DeploymentExcerpt(List<Component> components) {

    public DeploymentExcerpt {
        components = List.copyOf(components);
    }

    /**
     * One component.
     *
     * @param system          the system the deployment data files the component under, which may be named
     *                        differently from the architecture system
     * @param link            the component's page on the deployment site, with its version flow
     * @param current         the version on each environment it runs on, in staging order
     * @param lastDeployments its {@link DeploymentExcerpts#LAST_DEPLOYMENTS} latest deployments and
     *                        undeployments by start time, in every state, the newest first
     */
    public record Component(String name, SystemLink system, String link, List<Current> current,
                            List<Deployment> lastDeployments) {

        public Component {
            current = List.copyOf(current);
            lastDeployments = List.copyOf(lastDeployments);
        }
    }

    /** @param link the system's overview on the deployment site */
    public record SystemLink(String name, String link) {
    }

    /**
     * The version on one environment, and the deployment that put it there.
     *
     * @param environment the environment as the Deployment Log Service names it
     * @param deployedAt  when that deployment started; null where the deployment data does not say
     * @param state       that deployment's state; null where it is not stored
     * @param details     the deployment's details page
     */
    public record Current(String environment, String version, OffsetDateTime deployedAt, String state,
                          String details) {
    }

    /**
     * One deployment or undeployment.
     *
     * @param environment  the environment as the Deployment Log Service names it
     * @param version      the version deployed, or removed by an undeployment; null where none is known
     * @param state        such as {@code SUCCESS} or {@code STARTED}; null where the deployment data does not say
     * @param undeployment whether it removed the version rather than deployed it
     * @param details      the deployment's details page
     */
    public record Deployment(String environment, String version, OffsetDateTime startedAt, String state,
                             boolean undeployment, String details) {
    }
}
