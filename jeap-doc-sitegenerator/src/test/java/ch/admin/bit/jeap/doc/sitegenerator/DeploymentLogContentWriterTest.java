package ch.admin.bit.jeap.doc.sitegenerator;

import ch.admin.bit.jeap.doc.domain.DeploymentLogPresentationProperties;
import ch.admin.bit.jeap.doc.domain.DisplayTime;
import ch.admin.bit.jeap.doc.domain.PublicationProperties;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.ComponentType;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedComponent;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem;
import ch.admin.bit.jeap.doc.domain.architecture.Team;
import ch.admin.bit.jeap.doc.domain.content.DeploymentLogContent;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogArchitecture;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogArchitecture.EnvironmentModel;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogCurrentState;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDrift;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEntry;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEnvironments;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEnvironments.Environment;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssues;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogLinkLookup;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogActiveProjects;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogPages;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogPlans;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSystems;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogVersionFlows;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import ch.admin.bit.jeap.doc.domain.template.StructureTemplate;
import ch.admin.bit.jeap.doc.domain.template.StructureTemplates;
import ch.admin.bit.jeap.doc.markdown.Md;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The deployment site: what each page shows, where it links and what it says a limit left out.
 * <p>
 * {@link FakeDeploymentLog} stands in for what the import stored, and the real {@link DeploymentLogPages} decides
 * what is listed - its own test covers the rules. These cases are about the pages written from it.
 */
class DeploymentLogContentWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final Site SITE = new Site("deployments", "Deployments", null, null, null, null, List.of(),
            false, false, 1, null, DeploymentLogContent.SOURCE_ID);

    private static final SiteEnvironment PROD = new SiteEnvironment("prod", "PROD", "Production", 2, true, true);
    private static final SiteEnvironment DEV = new SiteEnvironment("dev", "DEV", "Development", 1, false, false);
    private static final Site ARCHITECTURE = new Site(Site.DEFAULT_SITE, "Architecture", null, null, null, null,
            List.of(DEV, PROD), false, false);

    @TempDir
    Path content;

    private final FakeDeploymentLog stored = new FakeDeploymentLog()
            .environments(new DeploymentLogEnvironments(List.of(
                    new Environment("DEV", 1, true, false), new Environment("REF", 2, false, false),
                    new Environment("PROD", 3, false, true)), "DEV", "PROD"))
            .systems(new DeploymentLogSystems(List.of(
                    new DeploymentLogSystems.SystemEntry("Shipping", "Logistics", List.of("ship"), List.of(
                            new DeploymentLogSystems.ComponentEntry("shipping-api", true),
                            new DeploymentLogSystems.ComponentEntry("shipping-ui", true))),
                    new DeploymentLogSystems.SystemEntry("orders", null, List.of(), List.of()))));
    private final DeploymentLogPresentationProperties limits = new DeploymentLogPresentationProperties();
    private final DeploymentLogArchitecture architecture = mock(DeploymentLogArchitecture.class);
    private final StructureTemplate template = mock(StructureTemplate.class);
    /** The source over what was stored, whose partition names the parts. */
    private final DeploymentLogContent source = new DeploymentLogContent(mock(DeploymentLogUpstream.class), stored,
            stored, new DeploymentLogActiveProjects(stored, stored, limits,
            Clock.fixed(NOW, ZoneId.of("Europe/Zurich"))));

    /** No architecture model was imported, unless a case says otherwise. */
    @BeforeEach
    void noArchitectureModel() {
        when(architecture.read()).thenReturn(new DeploymentLogArchitecture.Models(List.of()));
    }

    @Test
    void write_whenNothingWasImported_thenTheSiteSaysSo() throws IOException {
        FakeDeploymentLog empty = new FakeDeploymentLog();

        writerOver(empty).write(SITE, wholeSite(), content, NOW);

        Path tree = tree();
        assertThat(filesBelow(tree)).contains("index.md", "systems/index.md", "stages/index.md",
                "changes/index.md", "deployment.md").noneMatch(file -> file.startsWith("systems/x"));
        assertThat(Files.readString(tree.resolve("systems/index.md")))
                .contains("No system has been imported from the Deployment Log Service yet.");
        assertThat(Files.readString(tree.resolve("stages/index.md")))
                .contains("No environment has been imported from the Deployment Log Service yet.");
        assertThat(Files.readString(tree.resolve("changes/index.md")))
                .contains("No deployment has named a Jira issue yet.");
    }

    @Test
    void write_thenEveryPageThePlanHasIsWritten() throws IOException {
        landscape();

        writer().write(SITE, wholeSite(), content, NOW);

        assertThat(filesBelow(tree())).contains(
                "index.md",
                "systems/index.md",
                "systems/shipping/index.md",
                "systems/shipping/history/ref.md",
                "systems/shipping/history/prod.md",
                "systems/shipping/components/shipping-api.md",
                "systems/orders/index.md",
                "stages/index.md",
                "stages/dev.md", "stages/ref.md", "stages/prod.md",
                "changes/index.md",
                "changes/ship/index.md",
                "changes/ship/ship-7.md",
                "deployment.md")
                .describedAs("never deployed: no page").doesNotContain("systems/shipping/components/shipping-ui.md")
                .describedAs("no deployment on DEV: no history").doesNotContain("systems/shipping/history/dev.md");
    }

    /** Groups are what the index is sorted by; where no system has one, it is one table and no headings. */
    @Test
    void write_whenNoSystemHasAGroup_thenTheIndexIsOneTableWithoutGroupHeadings() throws IOException {
        FakeDeploymentLog ungrouped = new FakeDeploymentLog()
                .systems(new DeploymentLogSystems(List.of(
                        new DeploymentLogSystems.SystemEntry("orders", null, List.of(), List.of()),
                        new DeploymentLogSystems.SystemEntry("Shipping", " ", List.of(), List.of()))));

        writerOver(ungrouped).write(SITE, wholeSite(), content, NOW);

        String systems = Files.readString(tree().resolve("systems/index.md"));
        assertThat(systems).contains("[orders](/systems/orders/)").contains("[Shipping](/systems/shipping/)")
                .doesNotContain("## ");
    }

    @Test
    void write_thenTheSystemsAreListedByGroup() throws IOException {
        landscape();

        writer().write(SITE, wholeSite(), content, NOW);

        String systems = Files.readString(tree().resolve("systems/index.md"));
        assertThat(systems).contains("## Logistics").contains("## Without a group")
                .contains("[Shipping](/systems/shipping/)").contains("[orders](/systems/orders/)");
        assertThat(systems.indexOf("## Logistics")).isLessThan(systems.indexOf("## Without a group"));
    }

    @Test
    void write_thenTheSystemOverviewShowsTheCurrentStateAndLinksIntoTheArchitectureDocumentation()
            throws IOException {
        landscape();

        writer().write(SITE, wholeSite(), content, NOW);

        String overview = Files.readString(tree().resolve("systems/shipping/index.md"));
        assertThat(overview)
                .contains("Group: Logistics.")
                .contains("Also known as ship.")
                .contains("Architecture documentation: [Orders](https://doc.example.ch/docs/systems/orders/).")
                .contains("| Component | DEV | REF | PROD |")
                .contains("[shipping-api](/systems/shipping/components/shipping-api/)")
                .contains("`1.2.0` · [" + DisplayTime.of(hoursAgo(5)) + "](/deployment/?id=s2)")
                .contains("[REF](/systems/shipping/history/ref/): 2 deployments in the last 12 months");
        assertThat(overview).describedAs("never deployed: not listed, as in Confluence").doesNotContain("shipping-ui");
    }

    /** A cell's drift is its tone, and the legend below the table says what every tone means. */
    @Test
    void write_thenTheDriftOfACellIsItsToneAndTheLegendExplainsTheTones() throws IOException {
        landscape();

        writer().write(SITE, wholeSite(), content, NOW);

        String overview = Files.readString(tree().resolve("systems/shipping/index.md"));
        assertThat(overview)
                .contains("| :cell-tone[Missing on the next stage]{tone=info} `1.2.0` · [")
                .describedAs("no drift, no tone").contains("| `1.1.0` · [")
                .contains("**Legend** - development environments are not compared.")
                .contains("""
                        | Meaning |
                        | --- |
                        | :cell-tone[Same version on all non-development stages]{tone=positive} Same version on all \
                        non-development stages |
                        | :cell-tone[Higher version than on the next stage]{tone=caution} Higher version than on the \
                        next stage |
                        | :cell-tone[Missing on the next stage]{tone=info} Missing on the next stage |""");
        assertThat(overview.indexOf("| Component |")).isLessThan(overview.indexOf("**Legend**"));
    }

    @Test
    void write_whenNoCellHasATone_thenThereIsNoLegend() throws IOException {
        landscape();
        stored.currentState(new DeploymentLogCurrentState("Shipping", List.of(
                new DeploymentLogCurrentState.Component("shipping-api", true, List.of(
                        new DeploymentLogCurrentState.Cell("PROD", "1.1.0", hoursAgo(4), "s3",
                                DeploymentLogDrift.NONE))))));

        writer().write(SITE, wholeSite(), content, NOW);

        assertThat(Files.readString(tree().resolve("systems/shipping/index.md")))
                .doesNotContain(":cell-tone").doesNotContain("Legend");
    }

    @Test
    void toneOf_thenEveryDriftButNoneHasATone() {
        assertThat(DeploymentLogContentWriter.toneOf(DeploymentLogDrift.CONSISTENT)).isEqualTo(Md.CellTone.POSITIVE);
        assertThat(DeploymentLogContentWriter.toneOf(DeploymentLogDrift.LOWER_NEXT_STAGE))
                .isEqualTo(Md.CellTone.CAUTION);
        assertThat(DeploymentLogContentWriter.toneOf(DeploymentLogDrift.MISSING_NEXT_STAGE))
                .isEqualTo(Md.CellTone.INFO);
        assertThat(DeploymentLogContentWriter.toneOf(DeploymentLogDrift.NONE)).isNull();
        assertThat(DeploymentLogContentWriter.toneOf(null)).isNull();
    }

    /**
     * The diagram is drawn from what the page lists: one line per listed version, one point per listed
     * deployment, and the stages of the version flows.
     */
    @Test
    void write_thenTheComponentPageCarriesTheDataOfItsDiagramAsTheTableListsIt() throws IOException {
        landscape();
        limits.getFlow().setMaxDeploymentsPerVersion(2);
        stored.versionFlows(new DeploymentLogVersionFlows("Shipping", List.of(
                new DeploymentLogVersionFlows.Component("shipping-api", List.of(
                        new DeploymentLogVersionFlows.Version("1.2.0", hoursAgo(3), null, List.of(), List.of(
                                flowDeployment("s4", "prod", hoursAgo(3), "FAILURE"),
                                flowDeployment("s2", "REF", hoursAgo(5), "SUCCESS"),
                                // Beyond the maximum: neither in the table nor in the diagram.
                                flowDeployment("s0", "DEV", hoursAgo(6), "SUCCESS"))),
                        new DeploymentLogVersionFlows.Version("1.1.0", hoursAgo(30), null, List.of(), List.of(
                                flowDeployment("s1", "REF", hoursAgo(30), "SUCCESS"))))))));

        writer().write(SITE, wholeSite(), content, NOW);

        String component = Files.readString(tree().resolve("systems/shipping/components/shipping-api.md"));
        assertThat(component).contains("""
                ```jeap-version-flow
                {"stages":["DEV","REF","PROD"],"versions":[\
                {"name":"1.2.0","deployments":[["s4","PROD","%s","FAILURE"],["s2","REF","%s","SUCCESS"]]},\
                {"name":"1.1.0","deployments":[["s1","REF","%s","SUCCESS"]]}]}
                ```""".formatted(hoursAgo(3), hoursAgo(5), hoursAgo(30)));
        assertThat(component.indexOf("```jeap-version-flow")).describedAs("above the versions")
                .isLessThan(component.indexOf("## 1.2.0"));
    }

    @Test
    void write_whenAComponentHasNoVersionToShow_thenItsPageHasNoDiagram() throws IOException {
        landscape();
        stored.versionFlows(new DeploymentLogVersionFlows("Shipping", List.of()));

        writer().write(SITE, wholeSite(), content, NOW);

        assertThat(Files.readString(tree().resolve("systems/shipping/components/shipping-api.md")))
                .doesNotContain("jeap-version-flow");
    }

    @Test
    void write_thenTheComponentPageShowsTheVersionsAndLinksToTheComponentInTheArchitectureDocumentation()
            throws IOException {
        landscape();

        writer().write(SITE, wholeSite(), content, NOW);

        String component = Files.readString(tree().resolve("systems/shipping/components/shipping-api.md"));
        assertThat(component)
                .contains("A component of [Shipping](/systems/shipping/).")
                .contains("[shipping-api in Orders](https://doc.example.ch/docs/systems/orders/components/"
                          + "shipping-api/)")
                .contains("from its first successful deployment on DEV to its first successful deployment on PROD")
                .contains("## 1.2.0")
                .contains("Latency: 1 d.")
                .contains("| Started | Stage | Staging type | State | Target stages |")
                .contains("**AD")
                .contains("(/deployment/?id=s2)");
    }

    @Test
    void write_whenALimitCutsAList_thenThePageSaysHowManyAreNotListed() throws IOException {
        landscape();
        limits.getHistory().setMaxRows(1);

        writer().write(SITE, wholeSite(), content, NOW);

        assertThat(Files.readString(tree().resolve("systems/shipping/history/ref.md")))
                .contains("1 of 2 deployments in the last 12 months are shown; 1 more are not listed.");
    }

    /**
     * A stage's list is read live: the page carries the placeholder that names its environment, and no deployment
     * - so a deployment does not change it.
     */
    @Test
    void write_thenAStagePageNamesItsEnvironmentForTheListReadLive() throws IOException {
        landscape();

        writer().write(SITE, wholeSite(), content, NOW);

        assertThat(Files.readString(tree().resolve("stages/ref.md")))
                .contains("The deployments of all systems on REF in the last week, the newest first.")
                .contains("""
                        ```jeap-deployment-stage
                        {"environment":"REF","period":"week"}
                        ```""")
                .doesNotContain("s2", "shipping-api", "|");
    }

    @Test
    void write_thenTheChangesLinkToTheIssuesAndDetails() throws IOException {
        landscape();

        writer().write(SITE, wholeSite(), content, NOW);

        assertThat(Files.readString(tree().resolve("changes/ship/index.md")))
                .contains("| Issue | Reached | Failed higher | Latest deployment | Deployments |")
                .contains("[SHIP-7](https://jira.example.com/browse/SHIP-7)")
                .contains("[Deployments](/changes/ship/ship-7/)");
        assertThat(Files.readString(tree().resolve("changes/ship/ship-7.md")))
                .contains("The deployments whose changelog names SHIP-7")
                .contains("(/deployment/?id=s2)");
    }

    @Test
    void write_whenADeploymentOfAVersionHasNoStagingType_thenTheCellShowsNone() throws IOException {
        landscape();
        stored.versionFlows(new DeploymentLogVersionFlows("Shipping", List.of(
                new DeploymentLogVersionFlows.Component("shipping-api", List.of(
                        new DeploymentLogVersionFlows.Version("1.2.0", hoursAgo(5), null, List.of(),
                                List.of(new DeploymentLogVersionFlows.Deployment("s2", "REF", hoursAgo(5),
                                        "SUCCESS", null, List.of()))))))));

        writer().write(SITE, wholeSite(), content, NOW);

        String component = Files.readString(tree().resolve("systems/shipping/components/shipping-api.md"));
        assertThat(component).contains("| REF | - | SUCCESS |").doesNotContain("**").doesNotContain("Latency:");
    }

    /** Beyond the maximum of views an issue is still listed on its project's view, only without its own. */
    @Test
    void write_whenAnIssueGetsNoViewOfItsOwn_thenItIsListedWithoutALinkToOne() throws IOException {
        landscape();
        limits.getIssues().setMaxPages(1);
        stored.deployments(entry("s4", "shipping-api", "REF", hoursAgo(2), "1.3.0", "SHIP-8"))
                .jiraIssues(new DeploymentLogJiraIssues("SHIP", List.of(
                        new DeploymentLogJiraIssues.Issue("SHIP-7", "https://jira.example.com/browse/SHIP-7", "REF",
                                null, new DeploymentLogJiraIssues.LatestDeployment("s2", hoursAgo(5)),
                                List.of("s2")),
                        new DeploymentLogJiraIssues.Issue("SHIP-8", "https://jira.example.com/browse/SHIP-8", "REF",
                                null, new DeploymentLogJiraIssues.LatestDeployment("s4", hoursAgo(2)),
                                List.of("s4")))));

        writer().write(SITE, wholeSite(), content, NOW);

        String project = Files.readString(tree().resolve("changes/ship/index.md"));
        assertThat(project).contains("[SHIP-7](https://jira.example.com/browse/SHIP-7)")
                .contains("[Deployments](/changes/ship/ship-8/)")
                .doesNotContain("/changes/ship/ship-7/");
        assertThat(filesBelow(tree())).contains("changes/ship/ship-8.md").doesNotContain("changes/ship/ship-7.md");
    }

    /**
     * A project without an issue deployed in the activity period is not on the site: no view, no issue pages and
     * no entry in the changes index, as the Confluence pages leave it out. The index lists misspelt project keys
     * of old commit messages too.
     */
    @Test
    void write_whenNoIssueOfAProjectWasDeployedRecently_thenTheProjectIsNotOnTheSite() throws IOException {
        landscape();
        stored.jiraIssues(new DeploymentLogJiraIssues("SHIP", List.of(new DeploymentLogJiraIssues.Issue("SHIP-7",
                "https://jira.example.com/browse/SHIP-7", "REF", null,
                new DeploymentLogJiraIssues.LatestDeployment("s1", hoursAgo(24 * 40)), List.of("s1")))));

        writer().write(SITE, wholeSite(), content, NOW);

        assertThat(filesBelow(tree())).noneMatch(file -> file.startsWith("changes/ship"));
        assertThat(Files.readString(tree().resolve("changes/index.md"))).doesNotContain("SHIP");
    }

    /**
     * The pages are tables with few headings: none has a table of contents, which would take width from them on
     * the right-hand side.
     */
    @Test
    void write_thenNoPageHasATableOfContents() throws IOException {
        landscape();

        writer().write(SITE, wholeSite(), content, NOW);

        List<String> pages = filesBelow(tree()).stream().filter(file -> file.endsWith(".md")).toList();
        assertThat(pages).isNotEmpty();
        for (String page : pages) {
            assertThat(Files.readString(tree().resolve(page))).describedAs(page)
                    .contains("hide_table_of_contents: true");
        }
    }

    /** One page for every deployment's details: it keeps the sidebar but is not in it, nor in the search. */
    @Test
    void write_thenTheDetailsPageIsOutOfTheSidebarAndTheSearch() throws IOException {
        writer().write(SITE, wholeSite(), content, NOW);

        assertThat(Files.readString(tree().resolve("deployment.md")))
                .contains("slug: \"/deployment/\"")
                .contains("displayed_sidebar: \"docs\"")
                .contains("doc_sidebar: \"hidden\"")
                .contains("doc_search: \"exclude\"")
                .contains("```jeap-deployment-details");
    }

    /** The details page writes its times in the browser, and has to write them as the lists do. */
    @Test
    void write_thenTheSiteNamesTheZoneTheTimesAreWrittenIn() throws IOException {
        WrittenContent written = writer().write(SITE, wholeSite(), content, NOW);

        assertThat(written.siteMetadata())
                .containsEntry(DeploymentLogContentWriter.DISPLAY_TIME_ZONE, DisplayTime.zone().getId());
    }

    /**
     * What the site template is told is the same for every part, so that it moves no part's digest: no diagram
     * plugins, and the fixed way out of a system's or a Jira project's part.
     */
    @Test
    void write_thenEveryPartTellsTheTemplateTheSameAboutTheSite() throws IOException {
        landscape();

        WrittenContent shell = writer().write(SITE, part("shell"), content.resolve("shell"), NOW);
        WrittenContent system = writer().write(SITE, part("system-shipping"), content.resolve("system"), NOW);
        WrittenContent project = writer().write(SITE, part("changes-ship"), content.resolve("project"), NOW);

        assertThat(shell.siteMetadata())
                .containsEntry(DeploymentLogContentWriter.DIAGRAM_PLUGINS, false)
                .containsEntry(DeploymentLogContentWriter.WIDE_CONTENT, true)
                .containsEntry(DeploymentLogContentWriter.PART_WAY_OUT, List.of(
                        new DeploymentLogContentWriter.SiteLink("Start page", "/"),
                        new DeploymentLogContentWriter.SiteLink("Systems", "/systems/"),
                        new DeploymentLogContentWriter.SiteLink("Stages", "/stages/"),
                        new DeploymentLogContentWriter.SiteLink("Changes", "/changes/")));
        assertThat(system.siteMetadata()).isEqualTo(shell.siteMetadata());
        assertThat(project.siteMetadata()).isEqualTo(shell.siteMetadata());
    }

    /** The details link to the pages this build wrote, once it is published - so the writer hands them on. */
    @Test
    void write_thenThePagesWrittenAreHandedOnForTheDetailsToLinkTo() throws IOException {
        WrittenContent written = writer().write(SITE, wholeSite(), content, NOW);

        Clock clock = Clock.fixed(NOW, ZoneId.of("Europe/Zurich"));
        DeploymentLogPages pages = new DeploymentLogPages(stored, stored, stored, limits, clock,
                new DeploymentLogActiveProjects(stored, stored, limits, clock));
        assertThat(written.deploymentLinks()).isEqualTo(DeploymentLogLinkLookup.of(pages.plan(NOW)));
    }

    /**
     * A build over data that did not change writes the same pages, whenever it runs: no time derived from the
     * build's own is written into one, beyond the generation time the digest leaves out.
     */
    @Test
    void write_whenRunAgainLaterOverTheSameData_thenThePagesAreTheSame() throws IOException {
        landscape();
        Path later = Files.createDirectories(content.resolve("later"));
        Path first = Files.createDirectories(content.resolve("first"));

        writer().write(SITE, wholeSite(), first, NOW);
        writer().write(SITE, wholeSite(), later, NOW.plusSeconds(600));

        for (String file : filesBelow(first.resolve(SiteSources.SINGLE_TREE))) {
            assertThat(withoutGenerationTime(later.resolve(SiteSources.SINGLE_TREE).resolve(file)))
                    .describedAs(file)
                    .isEqualTo(withoutGenerationTime(first.resolve(SiteSources.SINGLE_TREE).resolve(file)));
        }
    }

    // --- By part -----------------------------------------------------------------------------------------------

    /** The shell writes the site's own pages, and no page of a system or a Jira project. */
    @Test
    void write_theShell_thenItWritesTheSitesOwnPagesAlone() throws IOException {
        landscape();

        writer().write(SITE, part("shell"), content, NOW);

        assertThat(filesBelow(tree())).containsExactlyInAnyOrder("index.md", "systems/index.md", "stages/index.md",
                "stages/dev.md", "stages/ref.md", "stages/prod.md", "changes/index.md", "deployment.md");
    }

    /**
     * A system's part writes its subtree and nothing else, routed from where its build mounts it, while its links
     * stay paths of the site.
     */
    @Test
    void write_aSystemsPart_thenItWritesItsSubtreeAlone() throws IOException {
        landscape();

        writer().write(SITE, part("system-shipping"), content, NOW);

        assertThat(filesBelow(tree())).containsExactlyInAnyOrder("systems/shipping/index.md",
                "systems/shipping/history/ref.md", "systems/shipping/history/prod.md",
                "systems/shipping/components/shipping-api.md");
        assertThat(Files.readString(tree().resolve("systems/shipping/index.md")))
                .contains("slug: \"/\"")
                .contains("[shipping-api](/systems/shipping/components/shipping-api/)");
        assertThat(Files.readString(tree().resolve("systems/shipping/history/ref.md")))
                .contains("slug: \"/history/ref/\"")
                .contains("[REF](/stages/ref/)");
    }

    @Test
    void write_aJiraProjectsPart_thenItWritesItsSubtreeAlone() throws IOException {
        landscape();

        writer().write(SITE, part("changes-ship"), content, NOW);

        assertThat(filesBelow(tree())).containsExactlyInAnyOrder("changes/ship/index.md", "changes/ship/ship-7.md");
        assertThat(Files.readString(tree().resolve("changes/ship/index.md")))
                .contains("slug: \"/\"")
                .contains("[Deployments](/changes/ship/ship-7/)");
        assertThat(Files.readString(tree().resolve("changes/ship/ship-7.md")))
                .contains("slug: \"/ship-7/\"")
                .contains("[Shipping](/systems/shipping/)");
    }

    /**
     * A part can be asked for after its system left the deployment log, and a build without content fails. It
     * writes a page that says so instead, until the part is removed as departed.
     */
    @Test
    void write_aPartWhoseSystemLeftThePlan_thenItWritesAPlaceholder() throws IOException {
        landscape();

        writer().write(SITE, part("system-catalog"), content, NOW);

        assertThat(filesBelow(tree())).containsExactly("systems/catalog/index.md");
        assertThat(Files.readString(tree().resolve("systems/catalog/index.md")))
                .contains("slug: \"/\"")
                .contains("doc_search: \"exclude\"")
                .contains("The Deployment Log Service no longer lists the system catalog.")
                .contains("[systems](/systems/)");
    }

    /**
     * The writer names the other parts, as its plan has them, so that the shell's links into them leave its link
     * check - while its links to its own pages stay inside it.
     */
    @Test
    void write_theShell_thenItsLinksIntoThePartsLeaveTheLinkCheck() throws IOException {
        landscape();
        SitePart shell = part("shell");

        WrittenContent written = writer().write(SITE, shell, content, NOW);
        CrossPartLinks.rewrite(content, shell, written.otherParts(),
                Map.of(SiteSources.SINGLE_TREE, new CrossPartLinks.EnvironmentLinks("", "/docs/site/deployments/")));

        assertThat(written.otherParts()).extracting(SitePart::id)
                .containsExactly("system-orders", "system-shipping", "changes-ship");
        assertThat(Files.readString(tree().resolve("index.md"))).contains("[Systems](/systems/)");
        assertThat(Files.readString(tree().resolve("systems/index.md")))
                .contains("[Shipping](pathname:///docs/site/deployments/systems/shipping/)");
        assertThat(Files.readString(tree().resolve("changes/index.md")))
                .contains("[SHIP](pathname:///docs/site/deployments/changes/ship/)");
    }

    /**
     * <b>Which pages a deployment links to is content of the part</b>, so a release that changes them republishes
     * the part, though its pages are the same. Sorted, and without the time of the plan, so the same links are
     * the same bytes at every build; and beside {@code site.json}, outside the tree Docusaurus publishes.
     */
    @Test
    void write_thenThePagesADeploymentLinksToAreWrittenBesideTheTree() throws IOException {
        landscape();

        writer().write(SITE, part("system-shipping"), content, NOW);
        String system = Files.readString(content.resolve(DeploymentLogContentWriter.LINKS_FILE));
        writer().write(SITE, part("shell"), content, NOW.plusSeconds(600));
        String shell = Files.readString(content.resolve(DeploymentLogContentWriter.LINKS_FILE));

        assertThat(system).isEqualTo("{\"systems\":{\"shipping\":\"/systems/shipping/\"},"
                + "\"components\":{\"shipping\":{\"shipping-api\":\"/systems/shipping/components/shipping-api/\"}},"
                + "\"issues\":{}}");
        assertThat(shell).isEqualTo("{\"systems\":{},\"components\":{},\"issues\":{}}");
        assertThat(filesBelow(tree())).doesNotContain(DeploymentLogContentWriter.LINKS_FILE);
    }

    /**
     * The shell builds no page of a system or a Jira project, so its Systems and Changes categories name them for
     * the sidebar to link to.
     */
    @Test
    void write_theShell_thenItsSystemsAndChangesCategoriesNameEveryPart() throws IOException {
        landscape();

        writer().write(SITE, part("shell"), content, NOW);

        assertThat(Files.readString(tree().resolve("systems/_category_.json"))).contains("""
                "partLinks": [
                      {"label": "orders", "path": "/systems/orders/"},
                      {"label": "Shipping", "path": "/systems/shipping/"}
                    ]""");
        assertThat(Files.readString(tree().resolve("changes/_category_.json"))).contains("""
                "partLinks": [
                      {"label": "SHIP", "path": "/changes/ship/"}
                    ]""");
    }

    /** A build of the whole site has every system and project in its own tree, and links none of them twice. */
    @Test
    void write_theWholeSite_thenItsCategoriesNameNoPart() throws IOException {
        landscape();

        writer().write(SITE, wholeSite(), content, NOW);

        assertThat(Files.readString(tree().resolve("systems/_category_.json"))).doesNotContain("partLinks");
        assertThat(Files.readString(tree().resolve("changes/_category_.json"))).doesNotContain("partLinks");
    }

    /**
     * Each part hands on the pages it writes that the details link to: a system's part its overview and component
     * pages, a Jira project's part its issue views, the shell and a placeholder none.
     */
    @Test
    void write_aPart_thenItHandsOnTheLinksToItsOwnPages() throws IOException {
        landscape();

        assertThat(writer().write(SITE, part("system-shipping"), content.resolve("system"), NOW).deploymentLinks())
                .isEqualTo(new DeploymentLogLinkLookup(NOW, Map.of("shipping", "/systems/shipping/"),
                        Map.of("shipping", Map.of("shipping-api", "/systems/shipping/components/shipping-api/")),
                        Map.of()));
        assertThat(writer().write(SITE, part("changes-ship"), content.resolve("project"), NOW).deploymentLinks())
                .isEqualTo(new DeploymentLogLinkLookup(NOW, Map.of(), Map.of(),
                        Map.of("ship-7", "/changes/ship/ship-7/")));
        assertThat(writer().write(SITE, part("shell"), content.resolve("shell"), NOW).deploymentLinks())
                .isEqualTo(DeploymentLogLinkLookup.none(NOW));
        assertThat(writer().write(SITE, part("system-catalog"), content.resolve("gone"), NOW).deploymentLinks())
                .isEqualTo(DeploymentLogLinkLookup.none(NOW));
    }

    /** Only the pages of a system link into the architecture documentation, so only its part reads the models. */
    @Test
    void write_theShellOrAJiraProjectsPart_thenNoArchitectureModelIsRead() throws IOException {
        landscape();
        DeploymentLogContentWriter writer = writer();

        writer.write(SITE, part("shell"), content.resolve("shell"), NOW);
        writer.write(SITE, part("changes-ship"), content.resolve("project"), NOW);
        verify(architecture, never()).read();

        writer.write(SITE, part("system-shipping"), content.resolve("system"), NOW);
        verify(architecture).read();
    }

    /**
     * The parts of a pass share a plan while nothing is imported - its time is what every period was counted back
     * from - and a part built after an import gets a plan that has what it stored.
     */
    @Test
    void write_partsOfAPass_thenTheyShareThePlanUntilAnImportEnds() throws IOException {
        landscape();
        DeploymentLogContentWriter writer = writer();
        writer.write(SITE, part("system-shipping"), content.resolve("system"), NOW);

        assertThat(writer.write(SITE, part("shell"), content.resolve("shell"), NOW.plusSeconds(60))
                .deploymentLinks().generatedAt()).isEqualTo(NOW);

        stored.systems(new DeploymentLogSystems(List.of(
                new DeploymentLogSystems.SystemEntry("Shipping", null, List.of(), List.of()),
                new DeploymentLogSystems.SystemEntry("Catalog", null, List.of(), List.of()))));
        Path later = content.resolve("later");
        assertThat(writer.write(SITE, part("shell"), later, NOW.plusSeconds(120)).deploymentLinks().generatedAt())
                .isEqualTo(NOW.plusSeconds(120));
        assertThat(Files.readString(later.resolve(SiteSources.SINGLE_TREE).resolve("systems/index.md")))
                .contains("Catalog");
    }

    /**
     * What a part is built for: a deployment of another system changes that system's pages, and neither the
     * content nor the digest of this system's part. Nor the shell's: its stages read their lists live.
     */
    @Test
    void write_whenAnotherSystemIsDeployed_thenTheContentAndTheDigestOfASystemsPartAndTheShellStayTheSame()
            throws IOException {
        landscape();
        Path before = Files.createDirectories(content.resolve("before"));
        Path after = Files.createDirectories(content.resolve("after"));
        Path shellBefore = Files.createDirectories(content.resolve("shell-before"));
        Path shellAfter = Files.createDirectories(content.resolve("shell-after"));
        Instant later = NOW.plusSeconds(600);
        writer().write(SITE, part("system-shipping"), before, NOW);
        writer().write(SITE, part("shell"), shellBefore, NOW);

        stored.deployments(new DeploymentLogEntry("o1", false, "SUCCESS", hoursAgo(1), hoursAgo(1).plusSeconds(60),
                        "ci", "orders", "orders-api", "PROD", List.of("CODE"), "3.0.0", List.of()))
                .currentState(new DeploymentLogCurrentState("orders", List.of(
                        new DeploymentLogCurrentState.Component("orders-api", true, List.of(
                                new DeploymentLogCurrentState.Cell("PROD", "3.0.0", hoursAgo(1), "o1",
                                        DeploymentLogDrift.NONE))))));
        writer().write(SITE, part("system-shipping"), after, later);
        writer().write(SITE, part("shell"), shellAfter, later);

        for (String file : filesBelow(before.resolve(SiteSources.SINGLE_TREE))) {
            assertThat(withoutGenerationTime(after.resolve(SiteSources.SINGLE_TREE).resolve(file)))
                    .describedAs(file)
                    .isEqualTo(withoutGenerationTime(before.resolve(SiteSources.SINGLE_TREE).resolve(file)));
        }
        assertThat(ContentDigest.of(after, volatileOf(later), "1.0.0"))
                .isEqualTo(ContentDigest.of(before, volatileOf(NOW), "1.0.0"));
        assertThat(ContentDigest.of(shellAfter, volatileOf(later), "1.0.0"))
                .describedAs("the shell's stages read their lists live")
                .isEqualTo(ContentDigest.of(shellBefore, volatileOf(NOW), "1.0.0"));
    }

    /** The timestamps of a run that the digest leaves out, as {@code SiteSources} hands them over. */
    private static SequencedSet<String> volatileOf(Instant generatedAt) {
        SequencedSet<String> timestamps = new LinkedHashSet<>();
        timestamps.add(generatedAt.toString());
        timestamps.add(DisplayTime.of(generatedAt));
        return timestamps;
    }

    @Test
    void periodText_thenAsPeopleSayIt() {
        assertThat(DeploymentLogContentWriter.periodText(Period.ofMonths(12))).isEqualTo("12 months");
        assertThat(DeploymentLogContentWriter.periodText(Period.ofDays(7))).isEqualTo("week");
        assertThat(DeploymentLogContentWriter.periodText(Period.ofDays(14))).isEqualTo("2 weeks");
        assertThat(DeploymentLogContentWriter.periodText(Period.ofDays(30))).isEqualTo("30 days");
        assertThat(DeploymentLogContentWriter.periodText(Period.of(1, 2, 0))).isEqualTo("1 year and 2 months");
    }

    @Test
    void durationText_thenToTheSecond() {
        assertThat(DeploymentLogContentWriter.durationText(Duration.ofSeconds(12))).isEqualTo("12 s");
        assertThat(DeploymentLogContentWriter.durationText(Duration.ofSeconds(185))).isEqualTo("3 min 5 s");
        assertThat(DeploymentLogContentWriter.durationText(Duration.ofMinutes(252))).isEqualTo("4 h 12 min");
        assertThat(DeploymentLogContentWriter.durationText(Duration.ofHours(50))).isEqualTo("2 d 2 h");
        assertThat(DeploymentLogContentWriter.durationText(Duration.ZERO)).isEqualTo("0 s");
    }

    /** Shipping on DEV, REF and PROD, with one Jira issue; its components are documented in the system Orders. */
    private void landscape() {
        stored.deployments(
                entry("s1", "shipping-api", "REF", hoursAgo(30), "1.1.0"),
                entry("s2", "shipping-api", "REF", hoursAgo(5), "1.2.0", "SHIP-7"),
                entry("s3", "shipping-api", "PROD", hoursAgo(4), "1.1.0"))
                .currentState(new DeploymentLogCurrentState("Shipping", List.of(
                        new DeploymentLogCurrentState.Component("shipping-api", true, List.of(
                                new DeploymentLogCurrentState.Cell("REF", "1.2.0", hoursAgo(5), "s2",
                                        DeploymentLogDrift.MISSING_NEXT_STAGE),
                                new DeploymentLogCurrentState.Cell("PROD", "1.1.0", hoursAgo(4), "s3",
                                        DeploymentLogDrift.NONE))))))
                .versionFlows(new DeploymentLogVersionFlows("Shipping", List.of(
                        new DeploymentLogVersionFlows.Component("shipping-api", List.of(
                                new DeploymentLogVersionFlows.Version("1.2.0", hoursAgo(5), Duration.ofHours(24),
                                        List.of(), List.of(new DeploymentLogVersionFlows.Deployment("s2", "REF",
                                        hoursAgo(5), "SUCCESS", "AD_HOC", List.of("PROD")))))))))
                .jiraProjects("SHIP")
                .jiraIssues(new DeploymentLogJiraIssues("SHIP", List.of(new DeploymentLogJiraIssues.Issue("SHIP-7",
                        "https://jira.example.com/browse/SHIP-7", "REF", null,
                        new DeploymentLogJiraIssues.LatestDeployment("s2", hoursAgo(5)), List.of("s2")))));
        DocumentedComponent api = new DocumentedComponent("shipping-api", "shipping-api", "Ships orders",
                ComponentType.BACKEND_SERVICE, new Team("Team Blue", null, null, null), "DEPLOYMENT_LOG",
                ZonedDateTime.parse("2026-08-27T04:00:00Z"), List.of(), null, null, null);
        DocumentedSystem orders = new DocumentedSystem("Orders", "orders", "Takes orders.", List.of(),
                new Team("Team Blue", null, null, null), List.of(api), List.of(), List.of());
        when(architecture.read()).thenReturn(new DeploymentLogArchitecture.Models(List.of(
                new EnvironmentModel(PROD, ArchitectureModel.of(List.of(orders))))));
        when(template.componentPage(any(), any())).thenReturn(Optional.of("/systems/orders/components/shipping-api/"));
    }

    private DeploymentLogContentWriter writer() {
        return writerOver(stored);
    }

    private DeploymentLogContentWriter writerOver(FakeDeploymentLog log) {
        when(architecture.architectureSite()).thenReturn(Optional.of(ARCHITECTURE));
        when(template.id()).thenReturn("arc42");
        PublicationProperties publication = new PublicationProperties();
        publication.setUrl("https://doc.example.ch");
        Clock clock = Clock.fixed(NOW, ZoneId.of("Europe/Zurich"));
        DeploymentLogActiveProjects activeProjects = new DeploymentLogActiveProjects(log, log, limits, clock);
        DeploymentLogPages pages = new DeploymentLogPages(log, log, log, limits, clock, activeProjects);
        return new DeploymentLogContentWriter(pages, new DeploymentLogPlans(pages, log),
                new DeploymentLogContent(mock(DeploymentLogUpstream.class), log, log, activeProjects), architecture,
                limits,
                new StructureTemplates(List.of(template)), new SiteUrls(publication, "/docs"));
    }

    private static DeploymentLogEntry entry(String externalId, String component, String environment,
                                            Instant startedAt, String version, String... jiraKeys) {
        return new DeploymentLogEntry(externalId, false, "SUCCESS", startedAt, startedAt.plusSeconds(185), "ci",
                "Shipping", component, environment, List.of("CODE"), version, List.of(jiraKeys));
    }

    private static DeploymentLogVersionFlows.Deployment flowDeployment(String externalId, String environment,
                                                                       Instant startedAt, String state) {
        return new DeploymentLogVersionFlows.Deployment(externalId, environment, startedAt, state, "STAGED",
                List.of());
    }

    private static Instant hoursAgo(int hours) {
        return NOW.minus(Duration.ofHours(hours));
    }

    private Path tree() {
        return content.resolve(SiteSources.SINGLE_TREE);
    }

    /** The whole site in one tree, which is what the search index is written from. */
    private static SitePart wholeSite() {
        return SitePart.wholeSiteOf(SITE);
    }

    private SitePart part(String id) {
        return source.partition().partOf(SITE, id).orElseThrow();
    }

    private static String withoutGenerationTime(Path file) throws IOException {
        try (Stream<String> lines = Files.lines(file)) {
            return lines.filter(line -> !line.startsWith("doc_generated_at")).collect(Collectors.joining("\n"));
        }
    }

    private static List<String> filesBelow(Path tree) throws IOException {
        try (Stream<Path> files = Files.walk(tree)) {
            return files.filter(Files::isRegularFile)
                    .map(file -> tree.relativize(file).toString().replace('\\', '/'))
                    .filter(file -> !file.endsWith("_category_.json"))
                    .toList();
        }
    }
}
