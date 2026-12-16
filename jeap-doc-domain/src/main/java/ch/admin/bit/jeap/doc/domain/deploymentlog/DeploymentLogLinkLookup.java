package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Which pages of the deployment site a deployment's details can link to, as builds wrote them.
 * <p>
 * <b>Taken from the plan the pages were written by, and stored once the part is published</b>, so that the
 * details read API links to the pages the published site has, without computing a plan of its own. Each part
 * contributes the pages it publishes: a system's part its overview and component pages, a Jira project's part its
 * issue views, the shell none. A read merges the parts of a site. A deployment that arrived after a part was built
 * links to the pages that build wrote: its system and component, where the site already had them, and none it has
 * not written yet.
 *
 * @param generatedAt when the plan the pages were written by was made; for a merged lookup, the newest of its parts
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

    /** The pages the whole site written by this plan has. */
    public static DeploymentLogLinkLookup of(DeploymentLogSitePlan plan) {
        Map<String, String> systems = new HashMap<>();
        Map<String, Map<String, String>> components = new HashMap<>();
        for (DeploymentLogSitePlan.PlannedSystem system : plan.systems()) {
            addSystem(system, systems, components);
        }
        Map<String, String> issues = new HashMap<>();
        plan.issuePages().forEach((key, page) -> issues.put(key, page.path()));
        return new DeploymentLogLinkLookup(plan.generatedAt(), systems, components, issues);
    }

    /** The pages the part of one system publishes: its overview and its component pages. */
    public static DeploymentLogLinkLookup ofSystem(DeploymentLogSitePlan plan,
                                                   DeploymentLogSitePlan.PlannedSystem system) {
        Map<String, String> systems = new HashMap<>();
        Map<String, Map<String, String>> components = new HashMap<>();
        addSystem(system, systems, components);
        return new DeploymentLogLinkLookup(plan.generatedAt(), systems, components, Map.of());
    }

    /** The pages the part of one Jira project publishes: the views of its issues. */
    public static DeploymentLogLinkLookup ofProject(DeploymentLogSitePlan plan,
                                                    DeploymentLogSitePlan.PlannedProject project) {
        Map<String, String> issues = new HashMap<>();
        plan.issuePages().forEach((key, page) -> {
            if (page.projectSlug().equals(project.slug())) {
                issues.put(key, page.path());
            }
        });
        return new DeploymentLogLinkLookup(plan.generatedAt(), Map.of(), Map.of(), issues);
    }

    /** No page to link to: what the shell and a placeholder publish. */
    public static DeploymentLogLinkLookup none(Instant generatedAt) {
        return new DeploymentLogLinkLookup(generatedAt, Map.of(), Map.of(), Map.of());
    }

    /**
     * The pages of several parts as one lookup. Where two name a page of the same key, the later one wins.
     *
     * @param parts at least one
     */
    public static DeploymentLogLinkLookup merged(List<DeploymentLogLinkLookup> parts) {
        Instant generatedAt = parts.stream().map(DeploymentLogLinkLookup::generatedAt).max(Comparator.naturalOrder())
                .orElseThrow(() -> new IllegalArgumentException("Nothing to merge."));
        Map<String, String> systems = new HashMap<>();
        Map<String, Map<String, String>> components = new HashMap<>();
        Map<String, String> issues = new HashMap<>();
        for (DeploymentLogLinkLookup part : parts) {
            systems.putAll(part.systems());
            part.components().forEach((system, ofSystem) ->
                    components.computeIfAbsent(system, key -> new HashMap<>()).putAll(ofSystem));
            issues.putAll(part.issues());
        }
        return new DeploymentLogLinkLookup(generatedAt, systems, components, issues);
    }

    private static void addSystem(DeploymentLogSitePlan.PlannedSystem system, Map<String, String> systems,
                                  Map<String, Map<String, String>> components) {
        String key = DeploymentLogSlugs.keyOf(system.name());
        // The first of two systems whose names differ only in case, as the plan finds it.
        if (systems.putIfAbsent(key, DeploymentLogPaths.system(system.slug())) != null) {
            return;
        }
        Map<String, String> ofSystem = new HashMap<>();
        system.componentSlug().forEach((component, slug) ->
                ofSystem.put(component, DeploymentLogPaths.component(system.slug(), slug)));
        if (!ofSystem.isEmpty()) {
            components.put(key, ofSystem);
        }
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
