package ch.admin.bit.jeap.doc.sitegenerator;

import ch.admin.bit.jeap.doc.domain.BuildProperties;
import ch.admin.bit.jeap.doc.domain.DeploymentLogPresentationProperties;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.PublicationProperties;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.SystemSitePartition;
import ch.admin.bit.jeap.doc.domain.content.DeploymentLogContent;
import ch.admin.bit.jeap.doc.domain.port.BuiltSite;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogArchitecture;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogCurrentState;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDrift;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEntry;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEnvironments;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEnvironments.Environment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssues;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinkLookup;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinks;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogActiveProjects;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogPages;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogPlans;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSystems;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogVersionFlows;
import ch.admin.bit.jeap.doc.domain.template.StructureTemplates;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Builds the deployment site with the real site generator: the pages {@link DeploymentLogContentWriter} writes
 * have to be ones the site template accepts, with its broken-link check on.
 * <p>
 * Like {@code GovernanceSiteBuilderIT}, it needs Node and the installed site template dependencies, and looks at
 * the static HTML the build produces. What the details page shows is drawn by the reader's browser; that is
 * {@code DeploymentSiteBrowserIT}'s business in {@code jeap-doc-web}.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DeploymentLogSiteBuilderIT {

    private static final Instant GENERATED_AT = Instant.parse("2026-12-10T10:00:00Z");
    private static final String DEPLOYMENTS = "deployments";
    private static final String BASE = "/docs/site/deployments/";

    private static final Pattern HREF = Pattern.compile("href=\"?([^\" >]+)");

    private final FakeDeploymentLog stored = new FakeDeploymentLog();

    private BuiltSite shell;
    private BuiltSite system;
    private BuiltSite project;
    private Path shellDirectory;
    private Path systemDirectory;
    private Path projectDirectory;

    @BeforeAll
    void buildTheParts(@TempDir Path workspaceRoot) throws Exception {
        BuildProperties properties = new BuildProperties();
        properties.setWorkspaceDirectory(workspaceRoot);
        properties.setNodeModulesDirectory(Path.of("target/site-install/node_modules").toAbsolutePath());
        // Test-speed switches: neither changes the HTML asserted here. DocusaurusSiteBuilderIT's shell keeps both.
        properties.setPerfLog(false);
        properties.setMinify(false);
        PublicationProperties publication = new PublicationProperties();
        publication.setUrl("https://doc.example.ch");

        SiteProperties configured = new SiteProperties();
        SiteProperties.Site deployments = new SiteProperties.Site();
        deployments.setTitle("Deployments");
        deployments.setPerEnvironment(false);
        deployments.setContent(DeploymentLogContent.SOURCE_ID);
        configured.getSites().put(DEPLOYMENTS, deployments);
        DocumentationSites sites = new DocumentationSites(configured);
        Site site = sites.find(DEPLOYMENTS).orElseThrow();

        fillTheSite();
        DeploymentLogPresentationProperties limits = new DeploymentLogPresentationProperties();
        limits.getHistory().setMaxRows(1);
        Clock clock = Clock.fixed(GENERATED_AT, ZoneId.of("Europe/Zurich"));
        DeploymentLogActiveProjects activeProjects = new DeploymentLogActiveProjects(stored, stored, limits, clock);
        DeploymentLogPages pages = new DeploymentLogPages(stored, stored, stored, limits, clock, activeProjects);
        DeploymentLogArchitecture architecture = mock(DeploymentLogArchitecture.class);
        when(architecture.read()).thenReturn(new DeploymentLogArchitecture.Models(List.of()));
        when(architecture.architectureSite()).thenReturn(Optional.empty());
        SiteUrls urls = new SiteUrls(publication, "/docs");

        DeploymentLogContent content = new DeploymentLogContent(mock(DeploymentLogUpstream.class), stored, stored,
                activeProjects);
        SiteSources writing = new SiteSources(urls, new DefaultResourceLoader(),
                List.of(new DeploymentLogContentWriter(pages, new DeploymentLogPlans(pages, stored), content,
                        architecture, limits, new StructureTemplates(List.of()), urls)), sites,
                new SystemSitePartition(NoArchitectureModel.INSTANCE, new NoCustomDocumentation()), properties,
                TestProvenance.of(configured, NoArchitectureModel.INSTANCE, new StructureTemplates(List.of())),
                new AboutThisDocumentation(), new PublicationProperties());
        var builder = new DocusaurusSiteBuilder(properties, new BuildWorkspaces(properties), new SiteTemplate(),
                new NodeProcess(properties), writing, new GenerationFingerprint(new SiteTemplate(), properties,
                        new NodeProcess(properties), new BuildWorkspaces(properties)));
        // The three kinds of part, as a publication builds them: each its own Docusaurus build with the broken-link
        // check on, and side by side, as build slots run them.
        List<String> partIds = List.of(SitePart.SHELL, "system-shipping", "changes-ship");
        try (ExecutorService builds = Executors.newFixedThreadPool(partIds.size())) {
            List<Future<BuiltSite>> parts = new ArrayList<>();
            for (int index = 0; index < partIds.size(); index++) {
                long buildId = index + 1L;
                SitePart part = content.partition().partOf(site, partIds.get(index)).orElseThrow();
                parts.add(builds.submit(() -> builder.generate(builder.prepare(buildId, site, part, GENERATED_AT))));
            }
            shell = parts.get(0).get();
            system = parts.get(1).get();
            project = parts.get(2).get();
            shellDirectory = shell.directory();
            systemDirectory = system.directory();
            projectDirectory = project.directory();
        }
    }

    /**
     * What the details read API links to once the parts are published: the pages each of them built, from the plan
     * it was built with.
     */
    @Test
    void generate_thenEachPartCarriesItsPagesTheDetailsLinkTo() {
        DeploymentLogLinkLookup links = DeploymentLogLinkLookup.merged(List.of(shell.deploymentLinks(),
                system.deploymentLinks(), project.deploymentLinks()));

        assertThat(links.generatedAt()).isEqualTo(GENERATED_AT);
        assertThat(links.linksOf("Shipping", "shipping-api", List.of("SHIP-7")))
                .isEqualTo(new DeploymentLogLinks("/systems/shipping/", "/systems/shipping/components/shipping-api/",
                        Map.of("SHIP-7", "/changes/ship/ship-7/")));
        assertThat(shell.deploymentLinks()).isEqualTo(DeploymentLogLinkLookup.none(GENERATED_AT));
        assertThat(system.deploymentLinks().issues()).isEmpty();
        assertThat(project.deploymentLinks().systems()).isEmpty();
    }

    /**
     * Each part builds its own pages, and only those. The pages link to each other, to the details page and into
     * the other parts, and the site template fails a build on a link inside it that leads nowhere - so builds
     * that succeed prove the paths linked to are the paths written.
     */
    @Test
    void generate_thenEachPartBuildsItsOwnPagesAndTheLinksBetweenThemResolve() throws Exception {
        assertThat(shellDirectory.resolve("index.html")).isRegularFile();
        assertThat(shellDirectory.resolve("systems/index.html")).isRegularFile();
        assertThat(shellDirectory.resolve("stages/ref/index.html")).isRegularFile();
        assertThat(shellDirectory.resolve("changes/index.html")).isRegularFile();
        assertThat(shellDirectory.resolve("deployment/index.html")).isRegularFile();
        assertThat(shellDirectory.resolve("systems/shipping")).doesNotExist();
        assertThat(shellDirectory.resolve("changes/ship")).doesNotExist();

        assertThat(systemDirectory.resolve("systems/shipping/index.html")).isRegularFile();
        assertThat(systemDirectory.resolve("systems/shipping/history/ref/index.html")).isRegularFile();
        assertThat(systemDirectory.resolve("systems/shipping/components/shipping-api/index.html")).isRegularFile();
        assertThat(systemDirectory.resolve("systems/index.html")).doesNotExist();

        assertThat(projectDirectory.resolve("changes/ship/index.html")).isRegularFile();
        assertThat(projectDirectory.resolve("changes/ship/ship-7/index.html")).isRegularFile();
        assertThat(projectDirectory.resolve("changes/index.html")).doesNotExist();

        String overview = read(systemDirectory.resolve("systems/shipping/index.html"));
        assertThat(overview).contains("Current state").contains("1.2.0")
                .contains(BASE + "systems/shipping/components/shipping-api/")
                .contains(BASE + "deployment/?id=s2");
        assertThat(read(systemDirectory.resolve("systems/shipping/history/ref/index.html")))
                .contains("1 of 2 deployments in the last 12 months are shown; 1 more are not listed.");
        assertThat(read(shellDirectory.resolve("systems/index.html"))).contains(BASE + "systems/shipping/");
    }

    /**
     * The shell's sidebar lists every system and Jira project under Systems and Changes, though it builds none of
     * their pages. A category starts closed, and is open on its own page.
     */
    @Test
    void generate_thenTheShellsSidebarLinksEverySystemAndJiraProject() throws Exception {
        assertThat(sidebarLinksOf(read(shellDirectory.resolve("index.html"))))
                .contains(BASE + "systems/", BASE + "stages/", BASE + "changes/");
        assertThat(sidebarLinksOf(read(shellDirectory.resolve("systems/index.html"))))
                .containsSubsequence(BASE + "systems/", BASE + "systems/shipping/", BASE + "stages/");
        assertThat(sidebarLinksOf(read(shellDirectory.resolve("changes/index.html"))))
                .containsSubsequence(BASE + "changes/", BASE + "changes/ship/");
    }

    /**
     * The sidebar of a system's or a Jira project's part shows its own pages and the way out: the start page, the
     * systems, the stages and the changes.
     */
    @Test
    void generate_thenTheSidebarOfASystemOrJiraProjectShowsItsOwnPagesAndTheWayOut() throws Exception {
        List<String> wayOut = List.of(BASE, BASE + "systems/", BASE + "stages/", BASE + "changes/");

        // A system's pages are under Systems, before Stages and Changes, as they sit in the shell's tree.
        assertThat(sidebarLinksOf(read(systemDirectory.resolve("systems/shipping/index.html"))))
                .containsExactly(BASE, BASE + "systems/", BASE + "systems/shipping/",
                        BASE + "systems/shipping/history/ref/", BASE + "systems/shipping/components/shipping-api/",
                        BASE + "stages/", BASE + "changes/");
        assertThat(sidebarLinksOf(read(projectDirectory.resolve("changes/ship/index.html"))))
                .startsWith(wayOut.toArray(String[]::new))
                .contains(BASE + "changes/ship/", BASE + "changes/ship/ship-7/")
                .doesNotContain(BASE + "systems/shipping/");
    }

    /**
     * The details page keeps the sidebar, so a reader arriving from a link can go on from it - but it is no
     * entry of the sidebar: it shows nothing without a deployment to show.
     */
    @Test
    void generate_thenTheDetailsPageShowsTheSidebarButIsNotListedInIt() throws Exception {
        String details = read(shellDirectory.resolve("deployment/index.html"));
        assertThat(details).contains("menu__link");
        assertThat(sidebarLinksOf(details)).isNotEmpty().doesNotContain(BASE + "deployment/");
        assertThat(sidebarLinksOf(read(shellDirectory.resolve("systems/index.html"))))
                .doesNotContain(BASE + "deployment/");
        assertThat(details).as("the component is drawn in the browser, not shown as a listing")
                .doesNotContain("language-jeap-deployment-details");
    }

    /** No part of this site carries the diagram plugins it does not use. */
    @Test
    void generate_thenNoPartCarriesPlantUmlOrMermaid() throws Exception {
        for (Path part : List.of(shellDirectory, systemDirectory, projectDirectory)) {
            try (Stream<Path> files = Files.walk(part)) {
                assertThat(files.filter(Files::isRegularFile)
                        .map(file -> part.relativize(file).toString())
                        .filter(name -> name.contains("mermaid") || name.contains("plantuml")
                                        || name.contains("graphviz")))
                        .describedAs("files of %s", part)
                        .isEmpty();
            }
        }
    }

    /**
     * The site template takes the directive the generator writes: the drifted cell has its tone and its meaning,
     * the legend its three tones, and no directive is left as text.
     */
    @Test
    void generate_thenTheCurrentStateHasItsTonesAndTheLegend() throws Exception {
        String overview = read(systemDirectory.resolve("systems/shipping/index.html"));

        assertThat(overview).contains("cellTone--info").contains("cellTone--positive").contains("cellTone--caution")
                .contains("Legend")
                .doesNotContain(":cell-tone");
        // The published HTML is minified: an attribute value may lose its quotes.
        assertThat(Pattern.compile("<span class=\"?cellTone__meaning\"? data-pagefind-ignore[^>]*> "
                                   + "\\(Missing on the next stage\\)</span>").matcher(overview).find())
                .describedAs("the meaning of the drifted cell, hidden and out of the search, in %s",
                        overview.substring(Math.max(0, overview.indexOf("cellTone--info") - 20),
                                Math.min(overview.length(), overview.indexOf("cellTone--info") + 400)))
                .isTrue();
    }

    /** The diagram is drawn from the page's block: a line per version, a point per deployment. */
    @Test
    void generate_thenTheComponentPageDrawsItsVersionFlow() throws Exception {
        String component = read(systemDirectory.resolve("systems/shipping/components/shipping-api/index.html"));

        assertThat(component).contains("data-jeap-version-flow").doesNotContain("language-jeap-version-flow")
                .containsPattern("data-version=\"?1\\.2\\.0").containsPattern("data-version=\"?1\\.1\\.0")
                .contains(BASE + "deployment/?id=s3");
        assertThat(Pattern.compile("<polyline").matcher(component).results().count())
                .describedAs("only the version with two deployments has a line").isOne();
        assertThat(Pattern.compile("<circle").matcher(component).results().count()).isEqualTo(3);
    }

    private void fillTheSite() {
        Instant now = GENERATED_AT;
        stored.environments(new DeploymentLogEnvironments(List.of(
                        new Environment("DEV", 1, true, false), new Environment("REF", 2, false, false),
                        new Environment("PROD", 3, false, true)), "DEV", "PROD"))
                .systems(new DeploymentLogSystems(List.of(new DeploymentLogSystems.SystemEntry("Shipping",
                        "Logistics", List.of(), List.of(new DeploymentLogSystems.ComponentEntry("shipping-api", true),
                        new DeploymentLogSystems.ComponentEntry("shipping-ui", true))))))
                .deployments(
                        entry("s1", "REF", now.minus(Duration.ofHours(30)), "1.1.0"),
                        entry("s2", "REF", now.minus(Duration.ofHours(5)), "1.2.0", "SHIP-7"),
                        entry("s3", "PROD", now.minus(Duration.ofHours(4)), "1.1.0"))
                .currentState(new DeploymentLogCurrentState("Shipping", List.of(
                        new DeploymentLogCurrentState.Component("shipping-api", true, List.of(
                                new DeploymentLogCurrentState.Cell("REF", "1.2.0", now.minus(Duration.ofHours(5)),
                                        "s2", DeploymentLogDrift.MISSING_NEXT_STAGE),
                                new DeploymentLogCurrentState.Cell("PROD", "1.1.0", now.minus(Duration.ofHours(4)),
                                        "s3", DeploymentLogDrift.NONE))))))
                .versionFlows(new DeploymentLogVersionFlows("Shipping", List.of(
                        new DeploymentLogVersionFlows.Component("shipping-api", List.of(
                                new DeploymentLogVersionFlows.Version("1.2.0", now.minus(Duration.ofHours(5)), null,
                                        List.of(), List.of(new DeploymentLogVersionFlows.Deployment("s2", "REF",
                                        now.minus(Duration.ofHours(5)), "SUCCESS", "AD_HOC", List.of()))),
                                new DeploymentLogVersionFlows.Version("1.1.0", now.minus(Duration.ofHours(4)), null,
                                        List.of(), List.of(
                                        new DeploymentLogVersionFlows.Deployment("s3", "PROD",
                                                now.minus(Duration.ofHours(4)), "FAILURE", "STAGED", List.of()),
                                        new DeploymentLogVersionFlows.Deployment("s1", "REF",
                                                now.minus(Duration.ofHours(30)), "SUCCESS", "STAGED",
                                                List.of()))))))))
                .jiraProjects("SHIP")
                .jiraIssues(new DeploymentLogJiraIssues("SHIP", List.of(new DeploymentLogJiraIssues.Issue("SHIP-7",
                        "https://jira.example.com/browse/SHIP-7", "REF", null,
                        new DeploymentLogJiraIssues.LatestDeployment("s2", now.minus(Duration.ofHours(5))),
                        List.of("s2")))));
    }

    private static DeploymentLogEntry entry(String externalId, String environment, Instant startedAt, String version,
                                            String... jiraKeys) {
        return new DeploymentLogEntry(externalId, false, "SUCCESS", startedAt, startedAt.plusSeconds(185), "ci",
                "Shipping", "shipping-api", environment, List.of("CODE"), version, List.of(jiraKeys));
    }

    private static String read(Path file) throws Exception {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    /**
     * The targets of the sidebar's links, in their order. The published HTML is minified: an attribute value may
     * have lost its quotes, and the attributes come in any order.
     */
    private static List<String> sidebarLinksOf(String html) {
        return Pattern.compile("<a\\s[^>]*>").matcher(html).results()
                .map(MatchResult::group)
                .filter(tag -> tag.contains("menu__link"))
                .map(HREF::matcher)
                .filter(Matcher::find)
                .map(match -> match.group(1))
                .toList();
    }
}
