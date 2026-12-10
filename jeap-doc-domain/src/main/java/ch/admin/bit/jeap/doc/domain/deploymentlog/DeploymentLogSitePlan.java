package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Which pages the deployment site has, and where: decided once from what the import stored, the display limits and
 * the time.
 * <p>
 * The site is written by it, and the details read API links by it, so that a link only leads to a page the site
 * has. A component, issue or history without a page is written as text.
 *
 * @param generatedAt     the time every period is counted back from
 * @param since           the start of the time window of every list
 * @param environments    in staging order
 * @param environmentSlug the slug of each environment, by its name folded to lower case
 * @param systems         every system of the systems index, sorted by name
 * @param projects        every Jira project of the Jira projects index, sorted by key
 * @param issuePages      the issues that get a view, by their key folded to lower case
 */
public record DeploymentLogSitePlan(Instant generatedAt, Instant since, DeploymentLogEnvironments environments,
                                    Map<String, String> environmentSlug, List<PlannedSystem> systems,
                                    List<PlannedProject> projects, Map<String, IssuePage> issuePages) {

    public DeploymentLogSitePlan {
        environmentSlug = Map.copyOf(environmentSlug);
        systems = List.copyOf(systems);
        projects = List.copyOf(projects);
        issuePages = Map.copyOf(issuePages);
    }

    /** The system of this name, ignoring case. */
    public Optional<PlannedSystem> system(String name) {
        if (name == null) {
            return Optional.empty();
        }
        String key = DeploymentLogSlugs.keyOf(name);
        return systems.stream().filter(system -> DeploymentLogSlugs.keyOf(system.name()).equals(key)).findFirst();
    }

    /** The overview of the system, empty for a system the site does not document. */
    public Optional<String> systemPath(String system) {
        return system(system).map(planned -> DeploymentLogPaths.system(planned.slug()));
    }

    /** The page of the component, empty where it has none. */
    public Optional<String> componentPath(String system, String component) {
        return system(system).flatMap(planned -> planned.componentPath(component));
    }

    /** The history of the system on the environment, empty where it has none. */
    public Optional<String> historyPath(String system, String environment) {
        return system(system).flatMap(planned -> planned.historyPath(environment, this));
    }

    /** The overview of the environment, empty for an environment the site does not know. */
    public Optional<String> stagePath(String environment) {
        return environmentSlugOf(environment).map(DeploymentLogPaths::stage);
    }

    /** The view of the issue, empty where it has none. */
    public Optional<String> issuePath(String issueKey) {
        return issueKey == null ? Optional.empty()
                : Optional.ofNullable(issuePages.get(DeploymentLogSlugs.keyOf(issueKey))).map(IssuePage::path);
    }

    public Optional<String> environmentSlugOf(String environment) {
        return environment == null ? Optional.empty()
                : Optional.ofNullable(environmentSlug.get(DeploymentLogSlugs.keyOf(environment)));
    }

    /**
     * A system the site documents.
     *
     * @param componentSlug       the slug of every component with a page, by its name folded to lower case
     * @param historyDeployments  how many deployments each environment with a history lists within the time
     *                            window, by the environment's name folded to lower case
     */
    public record PlannedSystem(String name, String slug, DeploymentLogSystems.SystemEntry entry,
                                Map<String, String> componentSlug, Map<String, Long> historyDeployments) {

        public PlannedSystem {
            componentSlug = Map.copyOf(componentSlug);
            historyDeployments = Map.copyOf(historyDeployments);
        }

        public Optional<String> componentPath(String component) {
            return component == null ? Optional.empty()
                    : Optional.ofNullable(componentSlug.get(DeploymentLogSlugs.keyOf(component)))
                            .map(componentSlug -> DeploymentLogPaths.component(slug, componentSlug));
        }

        public boolean hasComponentPage(String component) {
            return componentPath(component).isPresent();
        }

        Optional<String> historyPath(String environment, DeploymentLogSitePlan plan) {
            if (environment == null || !historyDeployments.containsKey(DeploymentLogSlugs.keyOf(environment))) {
                return Optional.empty();
            }
            return plan.environmentSlugOf(environment).map(environmentSlug ->
                    DeploymentLogPaths.history(slug, environmentSlug));
        }

        /** How many deployments the history of the environment has within the time window, 0 for none. */
        public long historyDeployments(String environment) {
            return historyDeployments.getOrDefault(DeploymentLogSlugs.keyOf(environment), 0L);
        }
    }

    /** A Jira project with its view. */
    public record PlannedProject(String key, String slug) {

        public String path() {
            return DeploymentLogPaths.project(slug);
        }
    }

    /** The view of one issue. */
    public record IssuePage(String key, String projectKey, String projectSlug, String slug) {

        public String path() {
            return DeploymentLogPaths.issue(projectSlug, slug);
        }
    }
}
