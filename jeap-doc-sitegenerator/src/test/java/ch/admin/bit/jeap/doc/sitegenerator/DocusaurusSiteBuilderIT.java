package ch.admin.bit.jeap.doc.sitegenerator;

import ch.admin.bit.jeap.doc.domain.ArchitectureImportProperties;
import ch.admin.bit.jeap.doc.domain.BuildProperties;
import ch.admin.bit.jeap.doc.domain.DocumentationSites;
import ch.admin.bit.jeap.doc.domain.PartKey;
import ch.admin.bit.jeap.doc.domain.PublicationProperties;
import ch.admin.bit.jeap.doc.domain.ReactionNetworkPublication;
import ch.admin.bit.jeap.doc.domain.SharedAssets;
import ch.admin.bit.jeap.doc.domain.Site;
import ch.admin.bit.jeap.doc.domain.SiteEnvironment;
import ch.admin.bit.jeap.doc.domain.SitePart;
import ch.admin.bit.jeap.doc.domain.SiteProperties;
import ch.admin.bit.jeap.doc.domain.SystemSitePartition;
import ch.admin.bit.jeap.doc.domain.architecture.ArchitectureModel;
import ch.admin.bit.jeap.doc.domain.architecture.DocumentedSystem;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ArchitectureSnapshot;
import ch.admin.bit.jeap.doc.domain.custom.CustomProperties;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelSource;
import ch.admin.bit.jeap.doc.domain.port.BuildMetrics;
import ch.admin.bit.jeap.doc.domain.port.BuiltSite;
import ch.admin.bit.jeap.doc.domain.template.StructureTemplates;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Builds a real documentation site with the real site generator.
 * <p>
 * It is the one test that proves the site template compiles and that the adapter can run it, and it is not
 * conditional: <b>Node is a precondition of this build</b>, in the way Docker is for the tests that need a
 * database. Its dependencies are installed into {@code target/site-install} before the integration tests run,
 * out of the same {@code jeap-doc-site} artifact and with the same {@code npm ci} an instance's image uses.
 * <p>
 * <b>Two builds, shared by every test</b>, because a build takes many seconds and what each test asks of it
 * does not get in another's way: the shell of a landscape with one system in it, and that system's own part.
 * The shell is built the way the most demanding instance builds it - worker threads, a logo of its own,
 * reactions in one environment only, and a page with links and one with diagrams. <b>It keeps the production
 * build options</b>, minification and the performance log included: other site builds in the tests switch them
 * off for speed, the system part here among them, so the shell is the build that proves an instance's options
 * still produce a site. What the configuration does without a build - the Explorer routes for any base URL, a
 * site without environments, the header bar of several sites, the sidebar - is {@link DocusaurusConfigTest}'s.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DocusaurusSiteBuilderIT {

    private static final Instant GENERATED_AT = Instant.parse("2026-08-25T10:15:30Z");
    private static final long SHELL_BUILD = 1;
    private static final long SYSTEM_BUILD = 2;

    private final ReactionNetworkPublication reactions = mock(ReactionNetworkPublication.class);

    private Path workspaceRoot;
    private Site site;
    private BuiltSite shell;
    private BuiltSite ofOneSystem;

    @BeforeAll
    void buildTheShellAndOneSystem(@TempDir Path workspaceRoot) throws IOException {
        this.workspaceRoot = workspaceRoot;
        BuildProperties properties = new BuildProperties();
        properties.setWorkspaceDirectory(workspaceRoot);
        properties.setNodeModulesDirectory(Path.of("target/site-install/node_modules").toAbsolutePath());
        properties.setSsgWorkerThreads(true);
        // Only DEV imports reactions, so the Explorer exists in one environment and not in the others.
        when(reactions.isEnabled("dev")).thenReturn(true);

        Path logo = Files.writeString(workspaceRoot.resolve("mark.svg"),
                "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 1 1\"><title>configured</title></svg>",
                StandardCharsets.UTF_8);
        SiteProperties siteProperties = new SiteProperties();
        SiteProperties.Site configured = new SiteProperties.Site();
        configured.setLogo(logo.toUri().toString());
        siteProperties.setSites(Map.of(Site.DEFAULT_SITE, configured));
        site = new DocumentationSites(siteProperties).find(Site.DEFAULT_SITE).orElseThrow();

        PublicationProperties publication = new PublicationProperties();
        publication.setUrl("https://doc.example.ch");
        SiteUrls urls = new SiteUrls(publication, "/docs");
        DocusaurusSiteBuilder builder = new DocusaurusSiteBuilder(properties, new BuildWorkspaces(properties),
                new SiteTemplate(), new NodeProcess(properties), sourcesReadingALandscape(urls, properties),
                new GenerationFingerprint(new SiteTemplate(), properties, new NodeProcess(properties),
                        new BuildWorkspaces(properties)));

        shell = builder.generate(builder.prepare(SHELL_BUILD, site, wholeSiteOf(site), GENERATED_AT));
        // The shell has proven the production options; the system part's assertions do not depend on them.
        properties.setPerfLog(false);
        properties.setMinify(false);
        ofOneSystem = builder.generate(builder.prepare(SYSTEM_BUILD, site, systemPartOf(site, "orders"),
                GENERATED_AT));
    }

    @Test
    void generate_thenEveryEnvironmentHasARootPageAndOnlyTheMainOneIsIndexed() throws IOException {
        // The main environment owns the site root, the others sit behind their prefix.
        assertThat(shell.directory().resolve("index.html")).isRegularFile();
        assertThat(shell.directory().resolve("dev/index.html")).isRegularFile();
        assertThat(shell.directory().resolve("ref/index.html")).isRegularFile();
        assertThat(shell.directory().resolve("abn/index.html")).isRegularFile();
        assertThat(shell.pageCount()).isPositive();
        assertThat(shell.sizeInBytes()).isPositive();
        assertThat(shell.docusaurusMillis()).isPositive();

        String page = Files.readString(shell.directory().resolve("index.html"));
        assertThat(page).contains("Switch environment").contains("PROD").contains("DEV");
        String development = Files.readString(shell.directory().resolve("dev/index.html"));
        assertThat(development).contains("Development").contains("noindex");
    }

    /**
     * Links have to survive the environment prefixing, in both of the shapes a documentation page uses them.
     * <p>
     * The plugin that prefixes root-relative links runs <b>before</b> Docusaurus resolves relative ones. The
     * other way round it would prefix a permalink Docusaurus had already resolved - `./other.md` in the DEV
     * tree becoming `/dev/dev/other` - and with `onBrokenLinks: 'throw'` that is a failed build of every
     * environment but the main one. Nothing generates links yet, so only a test says so.
     */
    @Test
    void generate_thenLinksCarryTheEnvironmentPrefixOnce() throws IOException {
        // The build not throwing is half of it - a link that resolved to nothing would have failed it. The
        // other half is that the prefixing did not double up, which only the emitted href shows.
        for (SiteEnvironment environment : site.environments()) {
            String tree = treeOf(environment);
            String route = "/docs/" + tree;
            Path page = shell.directory().resolve(tree + "linking/index.html");
            assertThat(page).describedAs("the linking page of %s", environment.id()).isRegularFile();

            // The generator minifies, so the attribute may or may not be quoted.
            String html = Files.readString(page, StandardCharsets.UTF_8);
            assertThat(html)
                    .describedAs("the relative link on the linking page of %s", environment.id())
                    .containsPattern("href=\"?" + Pattern.quote(route + "other/") + "[\"> ]");
            assertThat(html)
                    .describedAs("the root-relative link on the linking page of %s", environment.id())
                    .containsPattern("href=\"?" + Pattern.quote(route) + "[\"> ]");
            if (!environment.main()) {
                // What prefixing twice would have produced.
                assertThat(html).doesNotContain("/docs/" + environment.id() + "/" + environment.id() + "/");
            }
        }
    }

    @Test
    void generate_thenDiagramFencesBecomeFiguresWithNoImage() throws IOException {
        String page = Files.readString(shell.directory().resolve("diagrams/index.html"), StandardCharsets.UTF_8);
        // Whether the attribute value is quoted is the HTML minifier's business, not the plugin's.
        assertThat(page).containsPattern("data-plantuml-diagram=\"?plantuml")
                .containsPattern("data-plantuml-diagram=\"?dot");
        // The site's own logo and favicon are images; a diagram is not - it is its source, rendered in the
        // browser, so the figure the plugin writes carries no image at all.
        int seen = 0;
        int start = page.indexOf("<figure");
        while (start >= 0) {
            int openingEnd = page.indexOf('>', start);
            int end = page.indexOf("</figure>", openingEnd);
            assertThat(openingEnd).isGreaterThan(start);
            assertThat(end).isGreaterThan(openingEnd);
            if (page.substring(start, openingEnd).contains("data-plantuml-diagram")) {
                seen++;
                assertThat(page.substring(start, end)).doesNotContain("<img").doesNotContain(".png").doesNotContain(".svg");
            }
            start = page.indexOf("<figure", end + "</figure>".length());
        }
        assertThat(seen).as("both fences became diagram figures").isEqualTo(2);
    }

    /**
     * Only the environment that imports reactions gets the Explorer route, and no root page links it yet: the
     * navigation waits for the published marker, which is the browser's business.
     */
    @Test
    void generate_whenOnlyDevImportsReactions_thenOnlyDevHasTheExplorerAndNoRootLinksIt() throws IOException {
        for (SiteEnvironment environment : site.environments()) {
            String tree = treeOf(environment);
            Path explorer = shell.directory().resolve(tree + "reactions/index.html");
            String root = Files.readString(shell.directory().resolve(tree + "index.html"));
            if (environment.id().equals("dev")) {
                assertThat(explorer).isRegularFile();
                assertThat(Files.readString(explorer)).contains("<h1>Reaction Graph Explorer</h1>");
                assertThat(root).doesNotContainPattern("href=\"?" + Pattern.quote("/docs/dev/reactions/") + "[\"> ]");
            } else {
                assertThat(explorer).describedAs("the Explorer of %s", environment.id()).doesNotExist();
                assertThat(root).doesNotContain("Reaction Graph Explorer", "jeap-explorer-link");
            }
        }
    }

    /**
     * A site's own mark has to survive the build. It used to be written under the same name as the one the
     * template ships, and the generator copies its static directories <b>without overwriting</b> - so the
     * configured logo was skipped in favour of the default, silently and with nothing in the build output.
     */
    @Test
    void generate_whenTheSiteBringsItsOwnLogo_thenItIsTheOneInTheBuiltSite() throws IOException {
        // The site's own mark is published under its own path - the generator names it after what it is, not
        // after the file it came from.
        Path published = shell.directory().resolve("branding/logo.svg");
        assertThat(published).isRegularFile();
        assertThat(Files.readString(published, StandardCharsets.UTF_8)).contains("configured");
        // ...and the template's default is still there, untouched, for the sites that bring none.
        assertThat(Files.readString(shell.directory().resolve("img/logo.svg"), StandardCharsets.UTF_8))
                .doesNotContain("configured");
        // A site that names a logo but no favicon uses the logo as both, so the favicon must point at the file
        // that was actually written rather than at a name nothing wrote.
        assertThat(Files.readString(workspaceRoot.resolve(SHELL_BUILD + "/content/site.json"), StandardCharsets.UTF_8))
                .contains("\"logo\" : \"branding/logo.svg\"")
                .contains("\"favicon\" : \"branding/logo.svg\"");
    }

    @Test
    void generate_whenAPartCarriesOneSystem_thenItHasTheSystemsRoutesAndAWayOutPerEnvironment() throws IOException {
        // The same URLs the system would have had in a site built whole - which is the point of the split.
        assertThat(ofOneSystem.directory().resolve("systems/orders/index.html")).isRegularFile();
        assertThat(ofOneSystem.directory().resolve("dev/systems/orders/index.html")).isRegularFile();
        // And nothing above the system: the systems index and the root page are the shell's pages.
        assertThat(ofOneSystem.directory().resolve("index.html")).doesNotExist();
        assertThat(ofOneSystem.directory().resolve("reactions/index.html")).doesNotExist();
        assertThat(ofOneSystem.directory().resolve("dev/reactions/index.html")).doesNotExist();

        // The way out of the part, carrying the prefix of the environment the reader is in. Built without
        // that prefix, a reader in the dev tree landed in the main environment's index - and `pathname://` is
        // outside onBrokenLinks, so no build would ever have said so. The protocol is a build-time marker:
        // what reaches the page is a plain anchor, which is the whole reason it leaves the check.
        String inProduction = Files.readString(ofOneSystem.directory().resolve("systems/orders/index.html"),
                StandardCharsets.UTF_8);
        assertThat(inProduction).contains("All systems")
                .containsPattern("href=\"?" + Pattern.quote("/docs/systems/") + "[\"> ]");
        String inDevelopment = Files.readString(ofOneSystem.directory().resolve("dev/systems/orders/index.html"),
                StandardCharsets.UTF_8);
        assertThat(inDevelopment).contains("All systems")
                .doesNotContainPattern("href=\"?" + Pattern.quote("/docs/dev/reactions/") + "[\"> ]")
                .describedAs("the sidebar's way out carries the environment the reader is in")
                .containsPattern("href=\"?" + Pattern.quote("/docs/dev/systems/") + "[\"> ]")
                // What prefixing twice would have produced. The main environment's index is on this page too - the
                // footer of the site links to it from every tree, which is what a footer is - so its absence is not
                // what says the sidebar got the environment right; the href above is.
                .doesNotContain("/docs/dev/dev/");
    }

    /**
     * <b>The assumption the shared-asset scheme rests on</b>, and nothing asserted it: two parts of one site
     * emit byte-identical files for every shared name.
     * <p>
     * They are published to one prefix of the site, written by every part build, so a build overwriting
     * another's file has to be writing what was already there. Where it is not, the last part to finish
     * decides what the whole site loads - which is a site that renders differently depending on the order its
     * parts happened to build in, and nothing about the builds would look wrong.
     */
    @Test
    void generate_whenTwoPartsOfOneSiteAreBuilt_thenTheirSharedFilesAreTheSameBytes() throws IOException {
        Map<String, byte[]> sharedOfShell = sharedFilesOf(shell);
        Map<String, byte[]> sharedOfPart = sharedFilesOf(ofOneSystem);

        assertThat(sharedOfShell).describedAs("the shell emits shared files at all").isNotEmpty();
        assertThat(sharedOfPart).describedAs("and so does a part").isNotEmpty();
        assertThat(sharedOfPart).describedAs("the site's own logo, which every part publishes")
                .containsKey("branding/logo.svg");
        for (String name : sharedOfShell.keySet()) {
            if (sharedOfPart.containsKey(name)) {
                assertThat(sharedOfPart)
                        .describedAs("the shared file %s, which both parts publish to one prefix", name)
                        .containsEntry(name, sharedOfShell.get(name));
            }
        }
    }

    /**
     * <b>No bundle names the workspace it was built in.</b> Docusaurus bundles the whole site config into
     * {@code main.js}, so a path resolved to an absolute one there named the build's workspace. Each build has a
     * workspace of its own, so every build published a new {@code main.js} for unchanged code.
     */
    @Test
    void generate_thenNoBundleNamesTheWorkspaceItWasBuiltIn() throws IOException {
        String workspace = workspaceRoot.toAbsolutePath().toString();
        for (BuiltSite built : List.of(shell, ofOneSystem)) {
            try (Stream<Path> files = Files.walk(built.directory())) {
                List<Path> bundles = files.filter(file -> file.toString().endsWith(".js")).toList();
                assertThat(bundles).describedAs("the build emits bundles at all").isNotEmpty();
                for (Path bundle : bundles) {
                    assertThat(Files.readString(bundle, StandardCharsets.UTF_8))
                            .describedAs("the bundle %s", built.directory().relativize(bundle))
                            .doesNotContain(workspace);
                }
            }
        }
    }

    private static String treeOf(SiteEnvironment environment) {
        return environment.main() ? "" : environment.id() + "/";
    }

    /** The files of a build that go to the site's shared prefix, by their path within the site. */
    private static Map<String, byte[]> sharedFilesOf(BuiltSite built) throws IOException {
        Map<String, byte[]> shared = new LinkedHashMap<>();
        try (Stream<Path> files = Files.walk(built.directory())) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String path = built.directory().relativize(file).toString().replace('\\', '/');
                if (SharedAssets.holds(path)) {
                    shared.put(path, Files.readAllBytes(file));
                }
            }
        }
        return shared;
    }

    /** The part that carries the whole site: every environment and every system of it. */
    private static SitePart wholeSiteOf(Site site) {
        return new SitePart(PartKey.shellOf(site.id()), "the site itself", "",
                true, site.environments().stream().map(SiteEnvironment::id).toList(), List.of());
    }

    /** The part carrying one system, in every environment of the site - what the partition produces. */
    private static SitePart systemPartOf(Site site, String slug) {
        return new SitePart(PartKey.of(site.id(), "system-" + slug),
                "the system " + slug, "systems/" + slug, true,
                site.environments().stream().map(SiteEnvironment::id).toList(),
                site.environments().stream()
                        .map(environment -> environment.routePrefix() + "/systems/" + slug + "/").toList());
    }

    /**
     * Sources whose landscape has one system in it, read by every environment - plus, in the shell, a page or
     * two written beside the generator's own, so that a page reaches the site generator exactly the way a page
     * of real documentation does, without the production code needing a hook for it.
     */
    private SiteSources sourcesReadingALandscape(SiteUrls urls, BuildProperties properties) {
        return new SiteSources(urls, new DefaultResourceLoader(),
                List.of(new SystemDocumentationWriter(new SystemPages(OneSystemEverywhere.INSTANCE, NoMessageSchemas.INSTANCE,
                        NoArchitectureArtifacts.INSTANCE, NoArchitectureArtifacts.INSTANCE,
                        new NoCustomDocumentation(), NoCustomStorage.INSTANCE,
                        new CustomProperties(),
                        new StructureTemplates(List.of()),
                        new GeneratorProperties(),
                        new ArchitectureImportProperties(),
                        BuildMetrics.NONE, urls), mock(ReactionNetworkFiles.class), reactions),
                        new StaticSiteWriter(new NoCustomDocumentation(), new NoCustomStorage(),
                                new CustomProperties())),
                new DocumentationSites(new SiteProperties()),
                new SystemSitePartition(OneSystemEverywhere.INSTANCE, new NoCustomDocumentation()), properties,
                TestProvenance.of(OneSystemEverywhere.INSTANCE), new AboutThisDocumentation(), new PublicationProperties()) {
            @Override
            public WrittenContent write(long buildId, Site written, SitePart part, Path content,
                                        Instant generatedAt) throws IOException {
                WrittenContent writtenContent = super.write(buildId, written, part, content, generatedAt);
                if (part.tree().isEmpty()) {
                    writeLinkingAndDiagramPages(written, content);
                }
                return writtenContent;
            }
        };
    }

    private static void writeLinkingAndDiagramPages(Site site, Path content) throws IOException {
        for (SiteEnvironment environment : site.environments()) {
            Path tree = content.resolve(environment.id());
            Files.writeString(tree.resolve("other.md"), """
                    # The other page

                    Back to [the front page](/).
                    """, StandardCharsets.UTF_8);
            Files.writeString(tree.resolve("linking.md"), """
                    # Linking

                    A relative link to [the other page](./other.md), and a root-relative one to
                    [the front page](/).
                    """, StandardCharsets.UTF_8);
        }
        Files.writeString(content.resolve("prod/diagrams.md"), """
                # Diagrams

                ```plantuml
                @startuml
                component "jeap-doc-service" as doc
                @enduml
                ```

                ```dot
                digraph { upload -> build }
                ```
                """, StandardCharsets.UTF_8);
    }

    /** A landscape of one system, read by every environment of the site. */
    private static final class OneSystemEverywhere
            implements ArchitectureModelSource {

        private static final OneSystemEverywhere INSTANCE = new OneSystemEverywhere();

        @Override
        public boolean isConfiguredFor(String environment) {
            return true;
        }

        @Override
        public Optional<String> sourceUrlOf(String environment) {
            return Optional.of("https://archrepo.example.com/archrepo");
        }

        @Override
        public List<String> systemSlugsOf(String environment) {
            return List.of("orders");
        }

        @Override
        public ArchitectureSnapshot read(String environment) {
            return new ArchitectureSnapshot(
                    ArchitectureModel.of(List.of(
                            new DocumentedSystem("orders", "orders",
                                    "The orders system.", List.of(), null, List.of(),
                                    List.of(), List.of()))),
                    GENERATED_AT.minusSeconds(900));
        }

        @Override
        public Optional<Instant> lastSuccessfulImportAt(String environment) {
            return Optional.of(GENERATED_AT.minusSeconds(900));
        }
    }
}
