package ch.admin.bit.jeap.doc.sitegenerator;

import ch.admin.bit.jeap.doc.domain.DeploymentLogPresentationProperties;
import ch.admin.bit.jeap.doc.domain.DisplayTime;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedComponent;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem;
import ch.admin.bit.jeap.doc.domain.content.DeploymentLogContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogArchitecture;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogArchitecture.ComponentOwner;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogArchitecture.SystemOwner;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDrift;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEntry;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEnvironments.Environment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssueLink;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinkLookup;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogPages;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogPartition;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogPaths;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogPlans;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSitePlan;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSitePlan.PlannedProject;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSitePlan.PlannedSystem;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogVersionFlows;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.Cell;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.ComponentPage;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.IssueRow;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.IssueView;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.Listing;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.ProjectPages;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.Row;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.SystemOverview;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogViews.VersionView;
import ch.admin.bit.jeap.doc.domain.template.DocumentationPaths;
import ch.admin.bit.jeap.doc.domain.template.StructureTemplate;
import ch.admin.bit.jeap.doc.domain.template.StructureTemplates;
import ch.admin.bit.jeap.doc.markdown.CategoryFile;
import ch.admin.bit.jeap.doc.markdown.FrontMatter;
import ch.admin.bit.jeap.doc.markdown.Markdown;
import ch.admin.bit.jeap.doc.markdown.MarkdownWriter;
import ch.admin.bit.jeap.doc.markdown.Md;
import ch.admin.bit.jeap.doc.markdown.Md.CellTone;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static ch.admin.bit.jeap.doc.markdown.FrontMatter.frontMatter;

/**
 * Writes the deployment site: the systems with their current state, histories and component pages, the overviews
 * per stage, the Jira projects and issues, and the one details page of every deployment.
 * <p>
 * <b>By part</b> ({@link DeploymentLogPartition}): the shell writes the start page, the systems index, the stages,
 * the changes index and the details page; the part of a system writes that system's subtree, and the part of a Jira
 * project that project's. The search index is written from the whole site at once. A part whose system or project
 * has left the plan writes a placeholder, so that its build does not fail for want of content.
 * <p>
 * Every page comes from what the deployment-log import stored, within the display limits, by a plan the parts of a
 * pass share ({@link DeploymentLogPlans}). The only thing read from the architecture models is where the component
 * pages and system overviews link into the architecture documentation, so only the parts with those pages read
 * them. A link within the site is written only where the plan has the page; anything else is text.
 * <p>
 * <b>No absolute time derived from the build's own time is written into a page</b>: a period is named instead, so
 * that a build over unchanged data writes the same pages.
 */
@Component
@RequiredArgsConstructor
public class DeploymentLogContentWriter implements ContentWriter {

    static final String DETAILS_LANGUAGE = "jeap-deployment-details";

    /** The block the site template's {@code VersionFlow} component draws a component's diagram from. */
    static final String VERSION_FLOW_LANGUAGE = "jeap-version-flow";

    /**
     * The placeholder of a stage's list of deployments, which the site template's {@code DeploymentStage}
     * component reads live: every deployment changes the list, and a page carrying it was generated again for
     * every deployment, and the shell with it.
     */
    static final String STAGE_LANGUAGE = "jeap-deployment-stage";

    /** The file of the content the part's deployment links are written to - see {@code writeLinks}. */
    static final String LINKS_FILE = "deployment-links.json";

    /** The key of {@code site.json} that names the zone the details page writes its times in. */
    static final String DISPLAY_TIME_ZONE = "displayTimeZone";

    /**
     * The key of {@code site.json} that tells the site template to leave out PlantUML, Mermaid and the reaction
     * views: no page of this site has one, and each plugin adds to the fixed cost of every build of a part.
     */
    static final String DIAGRAM_PLUGINS = "diagramPlugins";

    /**
     * The key of {@code site.json} that tells the site template to give the pages the whole width beside the
     * sidebar: they are tables, and their pages hide the table of contents that would take the right-hand side.
     */
    static final String WIDE_CONTENT = "wideContent";

    /**
     * The key of {@code site.json} with the fixed links at the top of the sidebar of a system's or a Jira project's
     * part: the start page, the systems, the stages and the changes, which the shell builds.
     */
    static final String PART_WAY_OUT = "partWayOut";

    /** The front matter that keeps a page out of the sidebar - see {@code docusaurus.config.js}. */
    static final String SIDEBAR_KEY = "doc_sidebar";
    static final String HIDDEN = "hidden";

    private static final String INDEX_FILE = "index.md";
    private static final String MD = ".md";
    private static final String SOURCE = "deployment-log-service";
    private static final String SYSTEMS_LABEL = "Systems";
    private static final String STAGES_LABEL = "Stages";
    private static final String CHANGES_LABEL = "Changes";
    private static final String HISTORY_LABEL = "History";
    private static final String COMPONENTS_LABEL = "Components";
    private static final String STARTED = "Started";
    private static final String SYSTEM = "System";
    private static final String COMPONENT = "Component";
    private static final String ENVIRONMENT = "Environment";
    private static final String VERSION = "Version";
    private static final String TYPES = "Types";
    private static final String STATE = "State";
    private static final String DURATION = "Duration";
    private static final String STARTED_BY = "Started by";
    private static final String AD_HOC = "AD_HOC";

    /** What each tone of the current state means, in the order the legend lists them. */
    private static final Map<CellTone, String> LEGEND = legend();

    private static final ObjectMapper JSON = new ObjectMapper();

    private final DeploymentLogPages pages;
    /** The plan the parts of a pass share, as long as it stays current. */
    private final DeploymentLogPlans plans;
    /** Where the parts of the site come from, so that the shell's links into them leave its link check. */
    private final DeploymentLogContent content;
    private final DeploymentLogArchitecture architecture;
    private final DeploymentLogPresentationProperties limits;
    private final StructureTemplates templates;
    private final SiteUrls urls;

    @Override
    public String contentSource() {
        return DeploymentLogContent.SOURCE_ID;
    }

    @Override
    public WrittenContent write(Site site, SitePart part, Path contentDirectory, Instant generatedAt)
            throws IOException {
        return write(site, part, contentDirectory, plans.plan(generatedAt), generatedAt);
    }

    /** Writes one part from the given plan, which says which pages the whole site has. */
    WrittenContent write(Site site, SitePart part, Path contentDirectory, DeploymentLogSitePlan plan,
                         Instant generatedAt) throws IOException {
        Path tree = contentDirectory.resolve(SiteSources.SINGLE_TREE);
        Files.createDirectories(tree);
        DeploymentLogPartition partition = content.partition();
        // Only the pages of a system link into the architecture documentation; the other parts read no model.
        DeploymentLogArchitecture.Models models = part.carriesSystems() ? architecture.read()
                : DeploymentLogArchitecture.Models.NONE;
        Writing writing = new Writing(site, part, plan, models, generatedAt);

        // The pages written are those the details read API links to - once this build is published. The shell's
        // pages are none a deployment links to.
        DeploymentLogLinkLookup links;
        if (part.carriesWholeEnvironments()) {
            writeShell(tree, writing);
            links = DeploymentLogLinkLookup.none(plan.generatedAt());
            if (part.carriesSystems()) {
                // The whole site at once, which is what the search index is written from.
                for (PlannedSystem system : plan.systems()) {
                    writeSystem(systemDirectory(tree, system), system, writing);
                }
                for (PlannedProject project : plan.projects()) {
                    writeProject(projectDirectory(tree, project), project, writing);
                }
                links = DeploymentLogLinkLookup.of(plan);
            }
        } else {
            links = writeSubtree(tree, partition, writing);
        }
        // The other parts as this plan has them, and not as the indexes stand now: the shell links to the pages it
        // planned, and a link into a part leaves its link check only where a part is named for it.
        List<SitePart> others = partition.partsOf(site, plan).stream()
                .filter(other -> !other.key().equals(part.key()))
                .toList();
        writeLinks(contentDirectory, links);
        // Nothing here counts as an environment's model, and the build's own time is volatile already. The
        // details page writes its times in the browser, in the zone the lists are written in.
        return new WrittenContent(Map.of(), new LinkedHashSet<>(), siteMetadata(), links, others);
    }

    /**
     * The pages this part has that a deployment's details link to, as a file of the content - next to
     * {@code site.json}, outside every tree, so Docusaurus publishes nothing of it. A publication records the
     * lookup for the live read APIs; written here, it is in the part's digest too, so a release that changes which
     * pages are linked publishes the parts whose links changed, though their pages are the same.
     * <p>
     * Without the time of the plan, which every build has anew, and sorted, so the same links are the same bytes.
     */
    static void writeLinks(Path contentDirectory, DeploymentLogLinkLookup links) throws IOException {
        Map<String, Object> written = new LinkedHashMap<>();
        written.put("systems", new TreeMap<>(links.systems()));
        Map<String, Map<String, String>> components = new TreeMap<>();
        links.components().forEach((system, ofSystem) -> components.put(system, new TreeMap<>(ofSystem)));
        written.put("components", components);
        written.put("issues", new TreeMap<>(links.issues()));
        Files.writeString(contentDirectory.resolve(LINKS_FILE), JSON.writeValueAsString(written),
                StandardCharsets.UTF_8);
    }

    /**
     * What the site template is told about this content, the same for every part so that it moves no part's
     * digest: the zone the details page writes its times in, that the pages need none of the diagram plugins, that
     * they take the whole width, and the way out of a system's or a Jira project's part.
     */
    private static Map<String, Object> siteMetadata() {
        return Map.of(DISPLAY_TIME_ZONE, DisplayTime.zone().getId(),
                DIAGRAM_PLUGINS, false,
                WIDE_CONTENT, true,
                PART_WAY_OUT, List.of(
                        new SiteLink("Start page", DeploymentLogPaths.overview()),
                        new SiteLink(SYSTEMS_LABEL, DeploymentLogPaths.systems()),
                        new SiteLink(STAGES_LABEL, DeploymentLogPaths.stages()),
                        new SiteLink(CHANGES_LABEL, DeploymentLogPaths.changes())));
    }

    /** A link of the sidebar to a page of the site, as {@code site.json} carries it. */
    record SiteLink(String label, String path) {
    }

    /**
     * What every page of one build is written from.
     *
     * @param part the part being written, whose pages are routed from its own subtree
     */
    private record Writing(Site site, SitePart part, DeploymentLogSitePlan plan,
                           DeploymentLogArchitecture.Models models, Instant generatedAt) {

        /**
         * Whether the sidebar of this part lists the systems and the Jira projects as links to their parts: in the
         * shell, which builds none of their pages. A build of the whole site has them in its own tree.
         */
        boolean listsTheParts() {
            return part.carriesWholeEnvironments() && !part.carriesSystems();
        }

        /**
         * The route of a page of the site, as the front matter of this part has to give it: the part's build mounts
         * its subtree at the subtree's own path, and a slug is relative to where the build mounts it.
         */
        String routeOf(String path) {
            if (part.carriesWholeEnvironments()) {
                return path;
            }
            String base = "/" + part.tree();
            return path.startsWith(base + "/") ? path.substring(base.length()) : path;
        }
    }

    /** The site's own pages: the start page, the systems index, the stages, the changes index and the details. */
    private void writeShell(Path tree, Writing writing) throws IOException {
        writeStart(tree, writing);
        writeSystemsIndex(tree, writing);
        writeStages(tree, writing);
        writeChangesIndex(tree, writing);
        writeDetailsPage(tree, writing);
    }

    /**
     * The subtree of one system or one Jira project, or a placeholder where it has left the plan.
     *
     * @return the pages written that a deployment's details link to
     */
    private DeploymentLogLinkLookup writeSubtree(Path tree, DeploymentLogPartition partition, Writing writing)
            throws IOException {
        Site site = writing.site();
        SitePart part = writing.part();
        Optional<PlannedSystem> system = writing.plan().systems().stream()
                .filter(planned -> partition.systemPart(site, planned.slug()).key().equals(part.key()))
                .findFirst();
        if (system.isPresent()) {
            writeSystem(systemDirectory(tree, system.get()), system.get(), writing);
            return DeploymentLogLinkLookup.ofSystem(writing.plan(), system.get());
        }
        Optional<PlannedProject> project = writing.plan().projects().stream()
                .filter(planned -> partition.projectPart(site, planned.slug()).key().equals(part.key()))
                .findFirst();
        if (project.isPresent()) {
            writeProject(projectDirectory(tree, project.get()), project.get(), writing);
            return DeploymentLogLinkLookup.ofProject(writing.plan(), project.get());
        }
        writePlaceholder(tree.resolve(part.tree()), writing);
        return DeploymentLogLinkLookup.none(writing.plan().generatedAt());
    }

    /**
     * The one page of a part whose system or Jira project the deployment log no longer lists. A request for it can
     * still be pending, and a build without content fails; the part itself is removed once it has departed.
     */
    private void writePlaceholder(Path directory, Writing writing) throws IOException {
        String title = "No longer documented";
        MarkdownWriter page = new MarkdownWriter()
                .frontMatter(pageFrontMatter(title, "/" + writing.part().tree() + "/", 0, writing)
                        .put(SearchRecords.SEARCH_KEY, SearchRecords.EXCLUDED))
                .heading(1, title)
                .paragraph(Md.sentence("The Deployment Log Service no longer lists {}. The {} and the {} show what it "
                                       + "lists.", Md.text(writing.part().documents()),
                        Md.link(DeploymentLogPaths.systems(), "systems"),
                        Md.link(DeploymentLogPaths.changes(), "changes")));
        write(directory.resolve(INDEX_FILE), page);
    }

    private static Path systemDirectory(Path tree, PlannedSystem system) {
        return tree.resolve(DeploymentLogPaths.SYSTEMS_SEGMENT).resolve(system.slug());
    }

    private static Path projectDirectory(Path tree, PlannedProject project) {
        return tree.resolve(DeploymentLogPaths.CHANGES_SEGMENT).resolve(project.slug());
    }

    private void writeStart(Path tree, Writing writing) throws IOException {
        MarkdownWriter page = new MarkdownWriter()
                .frontMatter(pageFrontMatter(writing.site().title(), DeploymentLogPaths.overview(), 0, writing))
                .heading(1, writing.site().title())
                .paragraph("This site documents the deployments the Deployment Log Service recorded: what runs "
                           + "where, how each version moved through the stages, and which Jira issues were "
                           + "deployed.")
                .bulletList(List.of(
                        Md.sentence("{}: the current state of every system, its deployment history and the "
                                    + "versions of its components.",
                                Md.link(DeploymentLogPaths.systems(), SYSTEMS_LABEL)),
                        Md.sentence("{}: the recent deployments of all systems on one stage.",
                                Md.link(DeploymentLogPaths.stages(), STAGES_LABEL)),
                        Md.sentence("{}: the Jira issues the deployments named, by project.",
                                Md.link(DeploymentLogPaths.changes(), CHANGES_LABEL))))
                .paragraph(("The lists cover the last %s. The details of every deployment stay reachable "
                            + "through its deployment link, however old it is.")
                        .formatted(periodText(limits.getMaxAge())));
        write(tree.resolve(INDEX_FILE), page);
    }

    // --- Systems -----------------------------------------------------------------------------------------------

    /** The systems by group: those in a group under it, the others without one. */
    private void writeSystemsIndex(Path tree, Writing writing) throws IOException {
        Path systems = tree.resolve(DeploymentLogPaths.SYSTEMS_SEGMENT);
        Files.createDirectories(systems);
        Files.writeString(systems.resolve(CategoryFile.NAME), writing.listsTheParts()
                ? CategoryFile.linking(SYSTEMS_LABEL, 1, writing.plan().systems().stream()
                        .map(system -> new CategoryFile.PartLink(system.name(),
                                DeploymentLogPaths.system(system.slug())))
                        .toList())
                : CategoryFile.of(SYSTEMS_LABEL, 1), StandardCharsets.UTF_8);
        MarkdownWriter page = new MarkdownWriter()
                .frontMatter(pageFrontMatter(SYSTEMS_LABEL, DeploymentLogPaths.systems(), 0, writing))
                .heading(1, SYSTEMS_LABEL);
        Map<String, List<PlannedSystem>> byGroup = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        List<PlannedSystem> ungrouped = new ArrayList<>();
        for (PlannedSystem system : writing.plan().systems()) {
            String group = system.entry().group();
            if (group == null || group.isBlank()) {
                ungrouped.add(system);
            } else {
                byGroup.computeIfAbsent(group.strip(), key -> new ArrayList<>()).add(system);
            }
        }
        if (writing.plan().systems().isEmpty()) {
            page.paragraph("No system has been imported from the Deployment Log Service yet.");
        } else if (byGroup.isEmpty()) {
            page.table(List.of(SYSTEM, COMPONENTS_LABEL), systemRows(ungrouped));
        } else {
            for (Map.Entry<String, List<PlannedSystem>> group : byGroup.entrySet()) {
                page.heading(2, group.getKey()).table(List.of(SYSTEM, COMPONENTS_LABEL), systemRows(group.getValue()));
            }
            if (!ungrouped.isEmpty()) {
                page.heading(2, "Without a group").table(List.of(SYSTEM, COMPONENTS_LABEL), systemRows(ungrouped));
            }
        }
        write(systems.resolve(INDEX_FILE), page);
    }

    private static List<List<Markdown>> systemRows(List<PlannedSystem> systems) {
        return systems.stream()
                .map(system -> List.of(Md.link(DeploymentLogPaths.system(system.slug()), system.name()),
                        Md.text(String.valueOf(system.entry().components().size()))))
                .toList();
    }

    private void writeSystem(Path directory, PlannedSystem system, Writing writing) throws IOException {
        Files.createDirectories(directory);
        Files.writeString(directory.resolve(CategoryFile.NAME), CategoryFile.of(system.name()),
                StandardCharsets.UTF_8);
        writeSystemOverview(directory, system, writing);
        writeHistories(directory.resolve(DeploymentLogPaths.HISTORY_SEGMENT), system, writing);
        writeComponents(directory.resolve(DeploymentLogPaths.COMPONENTS_SEGMENT), system, writing);
    }

    private void writeSystemOverview(Path directory, PlannedSystem system, Writing writing) throws IOException {
        DeploymentLogSitePlan plan = writing.plan();
        SystemOverview overview = pages.systemOverview(plan, system);
        MarkdownWriter page = new MarkdownWriter()
                .frontMatter(pageFrontMatter(system.name(), DeploymentLogPaths.system(system.slug()), 0, writing))
                .heading(1, system.name());
        if (system.entry().group() != null && !system.entry().group().isBlank()) {
            page.paragraph(Md.sentence("Group: {}.", Md.text(system.entry().group())));
        }
        if (!system.entry().aliases().isEmpty()) {
            page.paragraph(Md.sentence("Also known as {}.", Md.joinWith(", ",
                    system.entry().aliases().stream().map(Md::text).toList())));
        }
        List<SystemOwner> owners = writing.models().ownersOf(overview.rows().shown().stream()
                .map(Row::component).toList());
        if (!owners.isEmpty()) {
            page.paragraph(Md.sentence("Architecture documentation: {}.", Md.joinWith(", ", owners.stream()
                    .map(owner -> Md.link(architectureUrl(owner.environment(),
                            DocumentationPaths.system(owner.system().slug())), owner.system().name()))
                    .toList())));
        }

        page.heading(2, "Current state");
        if (overview.rows().shown().isEmpty()) {
            page.paragraph("No component of this system runs on an environment.");
        } else if (overview.environments().isEmpty()) {
            page.paragraph("No environment has been imported from the Deployment Log Service yet.");
        } else {
            List<String> headers = new ArrayList<>();
            headers.add(COMPONENT);
            overview.environments().forEach(environment -> headers.add(environment.name()));
            page.table(headers, overview.rows().shown().stream()
                    .map(row -> currentStateRow(system, row))
                    .toList());
            truncation(page, overview.rows(), "components", null);
            boolean toned = overview.rows().shown().stream().flatMap(row -> row.cells().stream())
                    .anyMatch(cell -> cell != null && toneOf(cell.drift()) != null);
            if (toned) {
                page.paragraph(Md.sentence("{} - development environments are not compared.", Md.bold("Legend")))
                        .table(List.of("Meaning"), LEGEND.entrySet().stream()
                                .map(tone -> List.of(Md.cellTone(tone.getKey(), tone.getValue(),
                                        Md.text(tone.getValue()))))
                                .toList());
            }
        }

        List<Markdown> histories = new ArrayList<>();
        for (Environment environment : plan.environments().environments()) {
            plan.historyPath(system.name(), environment.name()).ifPresent(path -> histories.add(Md.sentence(
                    "{}: {} in the last {}", Md.link(path, environment.name()),
                    Md.text(count(system.historyDeployments(environment.name()), "deployment")),
                    Md.text(periodText(limits.getMaxAge())))));
        }
        page.heading(2, "Deployment history");
        if (histories.isEmpty()) {
            page.paragraph("No deployment of this system started in the last %s."
                    .formatted(periodText(limits.getMaxAge())));
        } else {
            page.bulletList(histories);
        }
        write(directory.resolve(INDEX_FILE), page);
    }

    private static List<Markdown> currentStateRow(PlannedSystem system, Row row) {
        List<Markdown> cells = new ArrayList<>();
        cells.add(system.componentPath(row.component())
                .map(path -> Md.link(path, row.component()))
                .orElseGet(() -> Md.text(row.component())));
        for (Cell cell : row.cells()) {
            cells.add(cell == null ? Markdown.EMPTY : currentStateCell(cell));
        }
        return cells;
    }

    private static Markdown currentStateCell(Cell cell) {
        Markdown version = Md.code(cell.version() == null ? MarkdownWriter.NOT_KNOWN : cell.version());
        Markdown content = version;
        if (cell.deployedAt() != null) {
            Markdown when = Md.text(DisplayTime.of(cell.deployedAt()));
            Markdown deployed = cell.externalId() == null ? when
                    : Md.link(DeploymentLogPaths.details(cell.externalId()), when);
            content = Md.joinWith(" · ", List.of(version, deployed));
        }
        CellTone tone = toneOf(cell.drift());
        return tone == null ? content : Md.cellTone(tone, LEGEND.get(tone), content);
    }

    /** The tone of a cell's drift, null where it has none. */
    static CellTone toneOf(DeploymentLogDrift drift) {
        if (drift == null) {
            return null;
        }
        return switch (drift) {
            case CONSISTENT -> CellTone.POSITIVE;
            case LOWER_NEXT_STAGE -> CellTone.CAUTION;
            case MISSING_NEXT_STAGE -> CellTone.INFO;
            case NONE -> null;
        };
    }

    private void writeHistories(Path directory, PlannedSystem system, Writing writing) throws IOException {
        DeploymentLogSitePlan plan = writing.plan();
        List<Environment> environments = plan.environments().environments();
        boolean any = false;
        for (int index = 0; index < environments.size(); index++) {
            Environment environment = environments.get(index);
            Optional<String> path = plan.historyPath(system.name(), environment.name());
            if (path.isEmpty()) {
                continue;
            }
            if (!any) {
                Files.createDirectories(directory);
                Files.writeString(directory.resolve(CategoryFile.NAME), CategoryFile.of(HISTORY_LABEL, 1),
                        StandardCharsets.UTF_8);
                any = true;
            }
            Listing<DeploymentLogEntry> history = pages.history(plan, system, environment);
            String title = "%s on %s".formatted(system.name(), environment.name());
            MarkdownWriter page = new MarkdownWriter()
                    .frontMatter(pageFrontMatter(title, path.get(), index, writing)
                            .put("sidebar_label", environment.name()))
                    .heading(1, "Deployment history of %s on %s".formatted(system.name(), environment.name()))
                    .paragraph(Md.sentence("The deployments of {} on {} in the last {}, the newest first.",
                            Md.link(DeploymentLogPaths.system(system.slug()), system.name()),
                            plan.stagePath(environment.name())
                                    .map(stage -> Md.link(stage, environment.name()))
                                    .orElseGet(() -> Md.text(environment.name())),
                            Md.text(periodText(limits.getMaxAge()))))
                    .table(List.of(STARTED, COMPONENT, VERSION, TYPES, STATE, DURATION, STARTED_BY),
                            history.shown().stream().map(entry -> List.of(started(entry),
                                    componentOf(plan, entry), versionOf(entry), typesOf(entry),
                                    Md.textOr(entry.state(), MarkdownWriter.NOT_KNOWN), durationOf(entry),
                                    Md.textOr(entry.startedBy(), MarkdownWriter.NOT_KNOWN))).toList());
            truncation(page, history, "deployments", limits.getMaxAge());
            write(directory.resolve(slugOf(path.get()) + MD), page);
        }
    }

    private void writeComponents(Path directory, PlannedSystem system, Writing writing) throws IOException {
        Map<String, ComponentPage> components = pages.components(writing.plan(), system);
        if (components.isEmpty()) {
            return;
        }
        Files.createDirectories(directory);
        Files.writeString(directory.resolve(CategoryFile.NAME), CategoryFile.of(COMPONENTS_LABEL, 2),
                StandardCharsets.UTF_8);
        for (ComponentPage component : components.values()) {
            Optional<String> path = system.componentPath(component.component());
            if (path.isPresent()) {
                writeComponent(directory.resolve(slugOf(path.get()) + MD), path.get(), component, writing);
            }
        }
    }

    private void writeComponent(Path file, String path, ComponentPage component, Writing writing) throws IOException {
        PlannedSystem system = component.system();
        MarkdownWriter page = new MarkdownWriter()
                .frontMatter(pageFrontMatter(component.component(), path, null, writing))
                .heading(1, component.component())
                .paragraph(Md.sentence("A component of {}.",
                        Md.link(DeploymentLogPaths.system(system.slug()), system.name())));
        writing.models().ownerOf(component.component()).flatMap(this::componentUrl).ifPresent(url ->
                page.paragraph(Md.sentence("Architecture documentation: {}.", Md.link(url.url(),
                        "%s in %s".formatted(component.component(), url.owner().system().name())))));

        if (component.versionFlowStart() != null && component.versionFlowEnd() != null) {
            page.paragraph(("The latency of a version is the time from its first successful deployment on %s to "
                            + "its first successful deployment on %s.")
                    .formatted(component.versionFlowStart(), component.versionFlowEnd()));
        }
        Listing<VersionView> versions = component.versions();
        if (versions.shown().isEmpty()) {
            page.paragraph("No version of this component was deployed to a stage of the version flows in the last "
                           + periodText(limits.getMaxAge()) + ".");
        } else {
            page.paragraph("The versions deployed in the last %s, the most recently deployed first."
                    .formatted(periodText(limits.getMaxAge())));
            truncation(page, versions, "versions", limits.getMaxAge());
            page.fence(VERSION_FLOW_LANGUAGE, versionFlow(component));
        }
        for (VersionView version : versions.shown()) {
            page.heading(2, version.name());
            List<Markdown> facts = new ArrayList<>();
            if (version.latestDeploymentAt() != null) {
                facts.add(Md.sentence("Latest deployment: {}.", Md.text(DisplayTime.of(version.latestDeploymentAt()))));
            }
            if (version.latency() != null) {
                facts.add(Md.sentence("Latency: {}.", Md.text(durationText(version.latency()))));
            }
            if (!version.jiraIssues().isEmpty()) {
                facts.add(Md.sentence("Jira issues: {}.", Md.joinWith(", ",
                        version.jiraIssues().stream().map(DeploymentLogContentWriter::jiraLink).toList())));
            }
            if (!facts.isEmpty()) {
                page.paragraph(Md.joinWith(" ", facts));
            }
            page.table(List.of(STARTED, "Stage", "Staging type", STATE, "Target stages"),
                    version.deployments().shown().stream().map(DeploymentLogContentWriter::flowRow).toList());
            truncation(page, version.deployments(), "deployments of this version", null);
        }
        write(file, page);
    }

    /**
     * The data of the component's diagram: its stages, and the versions and deployments the page lists - no more,
     * since the block is the largest part of the page. A deployment is {@code [external ID, stage, start, state]},
     * its stage spelt as the stages are; one without a start is in the table but not in the diagram.
     */
    static String versionFlow(ComponentPage component) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("stages", component.stages());
        List<Map<String, Object>> versions = new ArrayList<>();
        for (VersionView version : component.versions().shown()) {
            List<List<String>> deployments = version.deployments().shown().stream()
                    .filter(deployment -> deployment.startedAt() != null && deployment.environment() != null)
                    .map(deployment -> Arrays.asList(deployment.externalId(),
                            stageOf(component.stages(), deployment.environment()),
                            deployment.startedAt().toString(), deployment.state()))
                    .toList();
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", version.name());
            entry.put("deployments", deployments);
            versions.add(entry);
        }
        data.put("versions", versions);
        return JSON.writeValueAsString(data);
    }

    private static String stageOf(List<String> stages, String environment) {
        return stages.stream().filter(environment::equalsIgnoreCase).findFirst().orElse(environment);
    }

    private static Map<CellTone, String> legend() {
        Map<CellTone, String> legend = new EnumMap<>(CellTone.class);
        legend.put(CellTone.POSITIVE, "Same version on all non-development stages");
        legend.put(CellTone.CAUTION, "Higher version than on the next stage");
        legend.put(CellTone.INFO, "Missing on the next stage");
        return Collections.unmodifiableMap(legend);
    }

    private static List<Markdown> flowRow(DeploymentLogVersionFlows.Deployment deployment) {
        Markdown stagingType = deployment.stagingType() == null ? Markdown.EMPTY
                : AD_HOC.equals(deployment.stagingType()) ? Md.bold(deployment.stagingType())
                : Md.text(deployment.stagingType());
        return List.of(
                Md.link(DeploymentLogPaths.details(deployment.externalId()),
                        deployment.startedAt() == null ? deployment.externalId() : DisplayTime.of(deployment.startedAt())),
                Md.textOr(deployment.environment(), MarkdownWriter.NOT_KNOWN),
                stagingType,
                Md.textOr(deployment.state(), MarkdownWriter.NOT_KNOWN),
                Md.text(String.join(", ", deployment.finalDeploymentEnvironments())));
    }

    // --- Stages ------------------------------------------------------------------------------------------------

    private void writeStages(Path tree, Writing writing) throws IOException {
        DeploymentLogSitePlan plan = writing.plan();
        Path stages = tree.resolve(DeploymentLogPaths.STAGES_SEGMENT);
        Files.createDirectories(stages);
        Files.writeString(stages.resolve(CategoryFile.NAME), CategoryFile.of(STAGES_LABEL, 2),
                StandardCharsets.UTF_8);
        String period = periodText(periodOfStages());
        MarkdownWriter index = new MarkdownWriter()
                .frontMatter(pageFrontMatter(STAGES_LABEL, DeploymentLogPaths.stages(), 0, writing))
                .heading(1, STAGES_LABEL)
                .paragraph("The deployments of all systems on one stage in the last %s.".formatted(period));
        List<Markdown> links = new ArrayList<>();
        List<Environment> environments = plan.environments().environments();
        for (int position = 0; position < environments.size(); position++) {
            Environment environment = environments.get(position);
            Optional<String> path = plan.stagePath(environment.name());
            if (path.isEmpty()) {
                continue;
            }
            links.add(Md.link(path.get(), environment.name()));
            // The list itself is read live, see STAGE_LANGUAGE: what is written here moves only with the stages.
            MarkdownWriter page = new MarkdownWriter()
                    .frontMatter(pageFrontMatter(environment.name(), path.get(), position + 1, writing))
                    .heading(1, "Deployments on %s".formatted(environment.name()))
                    .paragraph("The deployments of all systems on %s in the last %s, the newest first."
                            .formatted(environment.name(), period))
                    .fence(STAGE_LANGUAGE, stageEntry(environment, period));
            write(stages.resolve(slugOf(path.get()) + MD), page);
        }
        if (links.isEmpty()) {
            index.paragraph("No environment has been imported from the Deployment Log Service yet.");
        } else {
            index.bulletList(links);
        }
        write(stages.resolve(INDEX_FILE), index);
    }

    /**
     * What the placeholder of a stage names: the environment, spelt as the Deployment Log Service lists it, and the
     * period its list covers, in the words of the paragraph above it. Both are fixed by the configuration, so the
     * placeholder moves with neither the time nor a deployment.
     */
    static String stageEntry(Environment environment, String period) {
        Map<String, String> entry = new LinkedHashMap<>();
        entry.put("environment", environment.name());
        entry.put("period", period);
        return JSON.writeValueAsString(entry);
    }

    private Period periodOfStages() {
        Period own = limits.getOverview().getMaxAge();
        return shorter(own, limits.getMaxAge());
    }

    // --- Changes -----------------------------------------------------------------------------------------------

    private void writeChangesIndex(Path tree, Writing writing) throws IOException {
        DeploymentLogSitePlan plan = writing.plan();
        Path changes = tree.resolve(DeploymentLogPaths.CHANGES_SEGMENT);
        Files.createDirectories(changes);
        Files.writeString(changes.resolve(CategoryFile.NAME), writing.listsTheParts()
                ? CategoryFile.linking(CHANGES_LABEL, 3, plan.projects().stream()
                        .map(project -> new CategoryFile.PartLink(project.key(), project.path()))
                        .toList())
                : CategoryFile.of(CHANGES_LABEL, 3), StandardCharsets.UTF_8);
        MarkdownWriter index = new MarkdownWriter()
                .frontMatter(pageFrontMatter(CHANGES_LABEL, DeploymentLogPaths.changes(), 0, writing))
                .heading(1, CHANGES_LABEL)
                .paragraph("The Jira projects whose issues deployments named.");
        if (plan.projects().isEmpty()) {
            index.paragraph("No deployment has named a Jira issue yet.");
        } else {
            index.bulletList(plan.projects().stream().map(project -> Md.link(project.path(), project.key())).toList());
        }
        write(changes.resolve(INDEX_FILE), index);
    }

    private void writeProject(Path directory, PlannedProject project, Writing writing) throws IOException {
        DeploymentLogSitePlan plan = writing.plan();
        ProjectPages projectPages = pages.project(plan, project);
        Files.createDirectories(directory);
        Files.writeString(directory.resolve(CategoryFile.NAME), CategoryFile.of(project.key()),
                StandardCharsets.UTF_8);
        String activity = periodText(shorter(limits.getChanges().getActivityPeriod(), limits.getMaxAge()));
        MarkdownWriter page = new MarkdownWriter()
                .frontMatter(pageFrontMatter(project.key(), project.path(), 0, writing))
                .heading(1, project.key())
                .paragraph(("The issues of %s deployed in the last %s, those not yet on a productive environment "
                            + "first.").formatted(project.key(), activity));
        Listing<IssueRow> issues = projectPages.view().issues();
        if (issues.shown().isEmpty()) {
            page.paragraph("No issue of %s was deployed in the last %s.".formatted(project.key(), activity));
        } else {
            page.table(List.of("Issue", "Reached", "Failed higher", "Latest deployment", "Deployments"),
                    issues.shown().stream().map(row -> List.of(
                            jiraLink(new DeploymentLogJiraIssueLink(row.issue().key(), row.issue().url())),
                            Md.textOr(row.issue().reached(), "N/A"),
                            Md.textOr(row.issue().failedHigher(), MarkdownWriter.NOT_KNOWN),
                            row.issue().latestDeployment() == null ? Markdown.EMPTY
                                    : Md.link(DeploymentLogPaths.details(row.issue().latestDeployment().externalId()),
                                    row.issue().latestDeployment().startedAt() == null
                                            ? row.issue().latestDeployment().externalId()
                                            : DisplayTime.of(row.issue().latestDeployment().startedAt())),
                            row.page() == null ? Markdown.EMPTY : Md.link(row.page().path(), "Deployments")))
                            .toList());
            truncation(page, issues, "issues", null);
        }
        write(directory.resolve(INDEX_FILE), page);
        for (IssueView issue : projectPages.issues()) {
            writeIssue(directory, issue, writing);
        }
    }

    private void writeIssue(Path directory, IssueView issue, Writing writing) throws IOException {
        DeploymentLogSitePlan plan = writing.plan();
        String key = issue.page().key();
        MarkdownWriter page = new MarkdownWriter()
                .frontMatter(pageFrontMatter(key, issue.page().path(), null, writing))
                .heading(1, key);
        if (issue.issue().url() != null) {
            page.paragraph(Md.sentence("{}.", Md.linkOrCode(issue.issue().url(), key + " in Jira")));
        }
        page.paragraph("The deployments whose changelog names %s, in the last %s, the newest first."
                .formatted(key, periodText(limits.getMaxAge())));
        Listing<DeploymentLogEntry> deployments = issue.deployments();
        if (deployments.shown().isEmpty()) {
            page.paragraph("No deployment naming %s started in the last %s."
                    .formatted(key, periodText(limits.getMaxAge())));
        } else {
            page.table(List.of(STARTED, ENVIRONMENT, SYSTEM, COMPONENT, VERSION, TYPES, STATE, STARTED_BY),
                    deployments.shown().stream().map(entry -> List.of(started(entry),
                            Md.textOr(entry.environment(), MarkdownWriter.NOT_KNOWN), systemOf(plan, entry),
                            componentOf(plan, entry), versionOf(entry), typesOf(entry),
                            Md.textOr(entry.state(), MarkdownWriter.NOT_KNOWN),
                            Md.textOr(entry.startedBy(), MarkdownWriter.NOT_KNOWN))).toList());
            truncation(page, deployments, "deployments", limits.getMaxAge());
        }
        write(directory.resolve(issue.page().slug() + MD), page);
    }

    // --- Details -----------------------------------------------------------------------------------------------

    /**
     * The one page every deployment's details are shown on. The site template's details component fills it in
     * the reader's browser from the details read API. It shows the sidebar but is not listed in it, and it is not
     * in the search.
     */
    private void writeDetailsPage(Path tree, Writing writing) throws IOException {
        MarkdownWriter page = new MarkdownWriter()
                .frontMatter(pageFrontMatter("Deployment", DeploymentLogPaths.details(), 99, writing)
                        .put("displayed_sidebar", "docs")
                        .put("hide_title", true)
                        .put(SIDEBAR_KEY, HIDDEN)
                        .put(SearchRecords.SEARCH_KEY, SearchRecords.EXCLUDED))
                .fence(DETAILS_LANGUAGE, "{}");
        write(tree.resolve(DeploymentLogPaths.DETAILS_SEGMENT + MD), page);
    }

    // --- Cells -------------------------------------------------------------------------------------------------

    private static Markdown started(DeploymentLogEntry entry) {
        String label = entry.startedAt() == null ? entry.externalId() : DisplayTime.of(entry.startedAt());
        return Md.link(DeploymentLogPaths.details(entry.externalId()), label);
    }

    private static Markdown systemOf(DeploymentLogSitePlan plan, DeploymentLogEntry entry) {
        return plan.systemPath(entry.system())
                .map(path -> Md.link(path, entry.system()))
                .orElseGet(() -> Md.textOr(entry.system(), MarkdownWriter.NOT_KNOWN));
    }

    private static Markdown componentOf(DeploymentLogSitePlan plan, DeploymentLogEntry entry) {
        return plan.componentPath(entry.system(), entry.component())
                .map(path -> Md.link(path, entry.component()))
                .orElseGet(() -> Md.textOr(entry.component(), MarkdownWriter.NOT_KNOWN));
    }

    private static Markdown versionOf(DeploymentLogEntry entry) {
        Markdown version = entry.version() == null ? Md.text(MarkdownWriter.NOT_KNOWN) : Md.code(entry.version());
        return entry.undeployment() ? Md.joinWith(" ", List.of(version, Md.text("(undeployed)"))) : version;
    }

    private static Markdown typesOf(DeploymentLogEntry entry) {
        List<String> types = new ArrayList<>(entry.deploymentTypes());
        if (entry.undeployment()) {
            types.addFirst("UNDEPLOYMENT");
        }
        return Md.text(String.join(", ", types));
    }

    private static Markdown durationOf(DeploymentLogEntry entry) {
        Duration duration = entry.duration();
        return duration == null ? Markdown.EMPTY : Md.text(durationText(duration));
    }

    private static Markdown jiraLink(DeploymentLogJiraIssueLink issue) {
        return issue.url() == null ? Md.text(issue.key()) : Md.linkOrCode(issue.url(), issue.key());
    }

    /**
     * States what a display limit left out. Nothing where nothing was cut.
     *
     * @param period the period the list covers, null where the list has none of its own
     */
    private static void truncation(MarkdownWriter page, Listing<?> listing, String what, Period period) {
        if (!listing.isCut()) {
            return;
        }
        String within = period == null ? "" : " in the last " + periodText(period);
        page.paragraph(Md.italic("%d of %d %s%s are shown; %d more are not listed."
                .formatted(listing.shown().size(), listing.total(), what, within, listing.more())));
    }

    // --- Links into the architecture documentation -------------------------------------------------------------

    private record ComponentUrl(ComponentOwner owner, String url) {
    }

    private Optional<ComponentUrl> componentUrl(ComponentOwner owner) {
        DocumentedSystem system = owner.system();
        DocumentedComponent component = owner.component();
        for (StructureTemplate template : templates.all()) {
            Optional<String> page = template.componentPage(system, component);
            if (page.isPresent()) {
                return Optional.of(new ComponentUrl(owner, architectureUrl(owner.environment(), page.get())));
            }
        }
        return Optional.empty();
    }

    /**
     * An absolute URL of a page of the architecture site: it is another site, outside this build's link check, so
     * the URL names the origin the documentation is published under.
     */
    private String architectureUrl(SiteEnvironment environment, String path) {
        Site site = architecture.architectureSite().orElseThrow();
        String base = urls.baseUrl(site);
        return urls.url() + base.substring(0, base.length() - 1) + environment.routePrefix() + path;
    }

    // --- Text --------------------------------------------------------------------------------------------------

    private static FrontMatter pageFrontMatter(String title, String slug, Integer position, Writing writing) {
        FrontMatter frontMatter = frontMatter()
                .put("title", title)
                .put("slug", writing.routeOf(slug))
                .put("sidebar_label", title);
        if (position != null) {
            frontMatter = frontMatter.put("sidebar_position", position);
        }
        // The pages are tables and their headings few: the table of contents would only take width from them.
        return frontMatter
                .put("hide_table_of_contents", true)
                .put("doc_status", "generated")
                .put("doc_source", SOURCE)
                .put("doc_generated_at", writing.generatedAt().toString())
                .put("doc_generated_at_display", DisplayTime.of(writing.generatedAt()));
    }

    /** The last segment of a page's path, which is its file name. */
    private static String slugOf(String path) {
        String trimmed = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return trimmed.substring(trimmed.lastIndexOf('/') + 1);
    }

    private static void write(Path file, MarkdownWriter page) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, page.text(), StandardCharsets.UTF_8);
    }

    private static String count(long value, String noun) {
        return value + " " + noun + (value == 1 ? "" : "s");
    }

    private static Period shorter(Period one, Period other) {
        LocalDate reference = LocalDate.of(2001, 1, 1);
        return reference.plus(one).isAfter(reference.plus(other)) ? other : one;
    }

    /** A period as people say it: {@code P12M} is "12 months", {@code P1Y2M} "1 year and 2 months". */
    static String periodText(Period period) {
        List<String> parts = new ArrayList<>();
        if (period.getYears() != 0) {
            parts.add(count(period.getYears(), "year"));
        }
        if (period.getMonths() != 0) {
            parts.add(count(period.getMonths(), "month"));
        }
        if (period.getDays() != 0) {
            parts.add(period.getDays() % 7 == 0 && period.getYears() == 0 && period.getMonths() == 0
                    ? count(period.getDays() / 7, "week") : count(period.getDays(), "day"));
        }
        if (parts.isEmpty()) {
            return "0 days";
        }
        if (parts.size() == 1 && parts.getFirst().startsWith("1 ")) {
            return parts.getFirst().substring(2);
        }
        return parts.size() == 1 ? parts.getFirst()
                : String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.getLast();
    }

    /** A duration to the second: {@code 4 h 12 min}, {@code 3 min 5 s}, {@code 12 s}. */
    static String durationText(Duration duration) {
        long seconds = Math.max(0, duration.toSeconds());
        long days = seconds / 86_400;
        long hours = seconds % 86_400 / 3_600;
        long minutes = seconds % 3_600 / 60;
        long rest = seconds % 60;
        List<String> parts = new ArrayList<>();
        if (days > 0) {
            parts.add(days + " d");
        }
        if (hours > 0) {
            parts.add(hours + " h");
        }
        if (minutes > 0 && days == 0) {
            parts.add(minutes + " min");
        }
        if (rest > 0 && days == 0 && hours == 0) {
            parts.add(rest + " s");
        }
        return parts.isEmpty() ? "0 s" : String.join(" ", parts);
    }
}
