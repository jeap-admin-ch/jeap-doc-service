package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.SitePartition;
import ch.admin.bit.jeap.doc.domain.Slugs;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Cuts the deployment site into its shell, one part per system and one part per Jira project.
 * <p>
 * A deployment changes the pages of its system, of the Jira projects its changelog names and the lists of the
 * shell, and nothing else. Built in these parts, it rebuilds those and leaves the others alone.
 * <ul>
 *     <li>{@code system-<slug>} owns {@code /systems/<slug>/}: the system overview, its histories and its
 *     component pages.</li>
 *     <li>{@code changes-<slug>} owns {@code /changes/<slug>/}: the view of the project and of its issues.</li>
 *     <li>The shell owns the rest: the start page, the systems index, the stages, the changes index and the
 *     details page.</li>
 * </ul>
 * The parts come from the systems and the Jira projects indexes the deployment-log import stored, never from an
 * architecture model, and are slugged as the site plan slugs them ({@link DeploymentLogSlugs}). A Jira project
 * has a part only while it is active ({@link DeploymentLogActiveProjects}), as the plan has its pages only then.
 */
public final class DeploymentLogPartition implements SitePartition {

    /** What the identifier of a system's part starts with, so that it cannot be the shell's. */
    static final String SYSTEM_PREFIX = "system-";

    /** What the identifier of a Jira project's part starts with: its pages are below {@code /changes/}. */
    static final String PROJECT_PREFIX = "changes-";

    private final DeploymentLogResourceRepository resources;
    private final DeploymentLogResourceContent content;
    private final DeploymentLogActiveProjects activeProjects;

    public DeploymentLogPartition(DeploymentLogResourceRepository resources, DeploymentLogResourceContent content,
                                  DeploymentLogActiveProjects activeProjects) {
        this.resources = resources;
        this.content = content;
        this.activeProjects = activeProjects;
    }

    @Override
    public String axis(Site site) {
        return "system and Jira project";
    }

    /**
     * The shell, then a part per system and a part per Jira project, each in the order of their names.
     * <p>
     * It reads the two indexes, and the stored issues of each listed Jira project to tell whether it is active.
     */
    @Override
    public List<SitePart> partsOf(Site site) {
        List<SitePart> parts = new ArrayList<>();
        parts.add(shellOf(site));
        DeploymentLogSlugs.ofSystems(systems()).values().forEach(slug -> parts.add(systemPart(site, slug)));
        DeploymentLogSlugs.ofProjects(projects()).values().forEach(slug -> parts.add(projectPart(site, slug)));
        return List.copyOf(parts);
    }

    /**
     * The parts the pages of the given plan are in: the shell, its systems and its Jira projects.
     * <p>
     * A build asks this rather than {@link #partsOf(Site)}, so that the parts it links to are the parts of the
     * pages it wrote, even when an import replaced an index meanwhile.
     */
    public List<SitePart> partsOf(Site site, DeploymentLogSitePlan plan) {
        List<SitePart> parts = new ArrayList<>();
        parts.add(shellOf(site));
        plan.systems().forEach(system -> parts.add(systemPart(site, system.slug())));
        plan.projects().forEach(project -> parts.add(projectPart(site, project.slug())));
        return List.copyOf(parts);
    }

    @Override
    public Optional<SitePart> partOf(Site site, String partId) {
        if (SitePart.SHELL.equals(partId)) {
            return Optional.of(shellOf(site));
        }
        return slugAfter(SYSTEM_PREFIX, partId).map(slug -> systemPart(site, slug))
                .or(() -> slugAfter(PROJECT_PREFIX, partId).map(slug -> projectPart(site, slug)));
    }

    /** The shell owns no subtree: it answers for whatever no system or project part claims. */
    @Override
    public SitePart shellOf(Site site) {
        return new SitePart(PartKey.shellOf(site.id()), "the site itself", "", false, environmentIdsOf(site),
                List.of());
    }

    /** The part of this system, or nothing for a system the systems index does not list. */
    @Override
    public List<SitePart> partsDocumenting(Site site, String environment, String systemName) {
        return partsNaming(site, List.of(systemName), List.of());
    }

    /**
     * The parts of the named systems and Jira projects, as their names are spelt upstream. A name the indexes do
     * not list has no part: the site has no page for it.
     */
    public List<SitePart> partsNaming(Site site, Collection<String> systemNames, Collection<String> projectKeys) {
        List<SitePart> parts = new ArrayList<>();
        if (!systemNames.isEmpty()) {
            Map<String, String> slugs = DeploymentLogSlugs.ofSystems(systems());
            slugsOf(systemNames, slugs).forEach(slug -> parts.add(systemPart(site, slug)));
        }
        if (!projectKeys.isEmpty()) {
            Map<String, String> slugs = DeploymentLogSlugs.ofProjects(projects());
            slugsOf(projectKeys, slugs).forEach(slug -> parts.add(projectPart(site, slug)));
        }
        return List.copyOf(parts);
    }

    /** The part of the system with this slug. */
    public SitePart systemPart(Site site, String slug) {
        return subtreePart(site, SYSTEM_PREFIX + slug, "the system " + slug, DeploymentLogPaths.system(slug), true);
    }

    /** The part of the Jira project with this slug. */
    public SitePart projectPart(Site site, String slug) {
        return subtreePart(site, PROJECT_PREFIX + slug, "the Jira project " + slug, DeploymentLogPaths.project(slug),
                false);
    }

    /**
     * A part that owns one subtree of the site's one tree. The prefix is what a request is matched against and
     * what the part's build mounts its content at, so the two cannot drift apart.
     */
    private static SitePart subtreePart(Site site, String id, String documents, String path, boolean system) {
        // The tree without its slashes: a path inside the content and inside the URL, both built from it.
        String tree = path.substring(1, path.length() - 1);
        return new SitePart(PartKey.of(site.id(), id), documents, tree, system, environmentIdsOf(site),
                List.of(path));
    }

    /** The slug after the prefix, empty where the identifier does not start with it or what follows is no slug. */
    private static Optional<String> slugAfter(String prefix, String partId) {
        if (partId == null || !partId.startsWith(prefix)) {
            return Optional.empty();
        }
        String slug = partId.substring(prefix.length());
        return Slugs.isSlug(slug) ? Optional.of(slug) : Optional.empty();
    }

    private static List<String> slugsOf(Collection<String> names, Map<String, String> slugs) {
        return names.stream()
                .filter(name -> name != null && !name.isBlank())
                .map(name -> slugs.get(DeploymentLogSlugs.keyOf(name)))
                .filter(slug -> slug != null)
                .distinct()
                .sorted()
                .toList();
    }

    private static List<String> environmentIdsOf(Site site) {
        return site.environments().stream().map(SiteEnvironment::id).toList();
    }

    private DeploymentLogSystems systems() {
        return resources.find(DeploymentLogResourceKind.SYSTEMS_INDEX, null)
                .flatMap(resource -> content.systems(resource.content()))
                .orElseGet(DeploymentLogSystems::none);
    }

    private List<String> projects() {
        return activeProjects.keys();
    }
}
