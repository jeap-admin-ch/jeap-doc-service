package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Which pages of the deployment site a deployment's details can link to, as one build wrote the site.
 * <p>
 * <b>Taken from the plan the pages were written by, and stored once the site is published</b>, so that the
 * details read API links to the pages the published site has, without computing a plan of its own. A deployment
 * that arrived after that build links to the pages that build wrote: its system and component, where the site
 * already had them, and none it has not written yet.
 *
 * @param generatedAt when the build wrote the pages
 * @param systems     the overview of every system, by its name folded to lower case
 * @param components  the page of every component that has one: by the system's name, then the component's,
 *                    both folded to lower case
 * @param issues      the view of every issue that has one, by its key folded to lower case
 */
public record DeploymentLogLinkLookup(Instant generatedAt, Map<String, String> systems,
                                      Map<String, Map<String, String>> components, Map<String, String> issues) {

    public DeploymentLogLinkLookup {
        Objects.requireNonNull(generatedAt, "generatedAt");
        systems = Map.copyOf(systems);
        Map<String, Map<String, String>> copied = new HashMap<>();
        components.forEach((system, ofSystem) -> copied.put(system, Map.copyOf(ofSystem)));
        components = Map.copyOf(copied);
        issues = Map.copyOf(issues);
    }

    /** The pages the site written by this plan has. */
    public static DeploymentLogLinkLookup of(DeploymentLogSitePlan plan) {
        Map<String, String> systems = new HashMap<>();
        Map<String, Map<String, String>> components = new HashMap<>();
        for (DeploymentLogSitePlan.PlannedSystem system : plan.systems()) {
            String key = DeploymentLogSlugs.keyOf(system.name());
            // The first of two systems whose names differ only in case, as the plan finds it.
            if (systems.putIfAbsent(key, DeploymentLogPaths.system(system.slug())) != null) {
                continue;
            }
            Map<String, String> ofSystem = new HashMap<>();
            system.componentSlug().forEach((component, slug) ->
                    ofSystem.put(component, DeploymentLogPaths.component(system.slug(), slug)));
            if (!ofSystem.isEmpty()) {
                components.put(key, ofSystem);
            }
        }
        Map<String, String> issues = new HashMap<>();
        plan.issuePages().forEach((key, page) -> issues.put(key, page.path()));
        return new DeploymentLogLinkLookup(plan.generatedAt(), systems, components, issues);
    }

    /**
     * Where the details of a deployment link to.
     *
     * @param jiraKeys the issues its changelog names; one without a view is left out
     */
    public DeploymentLogLinks linksOf(String system, String component, Collection<String> jiraKeys) {
        String systemKey = system == null ? null : DeploymentLogSlugs.keyOf(system);
        String componentPath = systemKey == null || component == null ? null
                : components.getOrDefault(systemKey, Map.of()).get(DeploymentLogSlugs.keyOf(component));
        Map<String, String> issuePages = new LinkedHashMap<>();
        for (String key : jiraKeys) {
            String path = key == null ? null : issues.get(DeploymentLogSlugs.keyOf(key));
            if (path != null) {
                issuePages.putIfAbsent(key, path);
            }
        }
        return new DeploymentLogLinks(systemKey == null ? null : systems.get(systemKey), componentPath, issuePages);
    }
}
