package ch.admin.bit.jeap.doc.sitegenerator;

import ch.admin.bit.jeap.doc.domain.BuildProperties;
import ch.admin.bit.jeap.doc.domain.port.SiteBuildException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What the site template's configuration makes of the files the generator writes into {@code content/}.
 * <p>
 * Read by the real Node, because a guard written in JavaScript is worth nothing until an interpreter has run
 * it - Node is a precondition of this build, in the way Docker is for the tests that need a database. The one
 * package the configuration imports is stubbed instead of installed: nothing here builds a site, and the real
 * build is {@link DocusaurusSiteBuilderIT}'s.
 */
class DocusaurusConfigTest {

    @TempDir
    Path workspace;

    private final NodeProcess node = new NodeProcess(new BuildProperties());

    /**
     * The generator always writes {@code part.environments}, so this is about what a failure says rather than
     * about a state a build reaches: every other read of the generated JSON in that file names the field it
     * missed, and a {@code TypeError} out of the middle of a configuration names nothing.
     */
    @Test
    void config_whenThePartNamesNoEnvironments_thenItSaysWhichFieldIsMissing() throws IOException {
        installTemplate();
        writeSite("""
                {"id": "default", "title": "Documentation", "baseUrl": "/",
                 "part": {"id": "shell", "shell": true, "carriesWholeEnvironments": true, "tree": ""}}
                """);
        writeEnvironments("""
                {"environments": [{"id": "prod", "label": "Production", "main": true, "hasSystems": false}]}
                """);

        assertThatThrownBy(() -> node.runAndCapture(workspace, "probe.js"))
                .isInstanceOf(SiteBuildException.class)
                .hasMessageContaining("part.environments")
                // Unguarded it is a TypeError out of the middle of the configuration, which names the field
                // only because Node happens to print the line it threw on.
                .hasMessageNotContaining("TypeError");
    }

    /**
     * The same for the flag that says whether this build wrote the site's own pages. A missing boolean reads as
     * false, so an unguarded one would build a shell whose sidebar lists no system and whose own links all
     * leave the broken-link check - a wrong site with nothing to fail on.
     */
    @Test
    void config_whenThePartDoesNotSayWhatItCarries_thenItSaysWhichFieldIsMissing() throws IOException {
        installTemplate();
        writeSite("""
                {"id": "default", "title": "Documentation", "baseUrl": "/",
                 "part": {"id": "shell", "shell": true, "tree": "", "environments": ["prod"]}}
                """);
        writeEnvironments("""
                {"environments": [{"id": "prod", "label": "Production", "main": true, "hasSystems": false}]}
                """);

        assertThatThrownBy(() -> node.runAndCapture(workspace, "probe.js"))
                .isInstanceOf(SiteBuildException.class)
                .hasMessageContaining("part.carriesWholeEnvironments")
                .hasMessageNotContaining("TypeError");
    }

    /**
     * A sidebar link is built from the label and the path of a system, and it leaves the broken-link check -
     * so an entry missing one of them would publish a dead link that no build could have caught.
     */
    @Test
    void config_whenASystemOfTheLandscapeHasNoPath_thenItIsLeftOutOfTheSidebar() throws IOException {
        installTemplate();
        writeSite("""
                {"id": "default", "title": "Documentation", "baseUrl": "/",
                 "part": {"id": "shell", "shell": true, "carriesWholeEnvironments": true, "tree": "",
                          "environments": ["prod"]}}
                """);
        writeEnvironments("""
                {"environments": [{"id": "prod", "label": "Production", "main": true, "hasSystems": true,
                  "systems": [{"label": "orders", "path": "/systems/orders/"}, {"label": "shipping"}]}]}
                """);

        String sidebar = node.runAndCapture(workspace, "probe.js");

        assertThat(sidebar)
                .contains("pathname:///systems/orders/")
                .describedAs("an entry with no path is left out rather than linked to undefined")
                .doesNotContain("undefined");
    }

    /**
     * A site without environments is one docs instance, mounted at the site root from the one tree - with no
     * switcher in the navbar and no environments in the footer.
     */
    @Test
    void config_whenTheSiteHasNoEnvironments_thenTheOneTreeIsServedAtTheRootWithNothingToSwitch()
            throws IOException {
        installTemplate();
        writeSite("""
                {"id": "handbook", "title": "Handbook", "baseUrl": "/site/handbook/", "perEnvironment": false,
                 "part": {"id": "shell", "shell": true, "carriesWholeEnvironments": true, "tree": "",
                          "environments": []}}
                """);
        writeContent("environments.json", """
                {"environments": []}
                """);
        Files.createDirectories(workspace.resolve("content/" + SiteSources.SINGLE_TREE));
        Files.writeString(workspace.resolve("layout.js"), """
                const config = require('./docusaurus.config.js');
                const docs = config.plugins
                    .filter((plugin) => Array.isArray(plugin))
                    .filter((plugin) => plugin[0] === '@docusaurus/plugin-content-docs')
                    .map((plugin) => ({id: plugin[1].id, path: plugin[1].path, route: plugin[1].routeBasePath}));
                console.log(JSON.stringify({
                    docs,
                    navbar: config.themeConfig.navbar.items.map((item) => item.type),
                    footer: config.themeConfig.footer.links.map((group) => group.title),
                }));
                """, StandardCharsets.UTF_8);

        String layout = node.runAndCapture(workspace, "layout.js");

        assertThat(layout).contains("""
                "docs":[{"id":"tree","path":"content/tree","route":"/"}]""".strip());
        assertThat(layout).contains("""
                "navbar":["search"]""".strip());
        assertThat(layout).contains("""
                "footer":["Documentation"]""".strip());
    }

    /**
     * An instance of several sites: the tabs go left in the header bar, the instance's title beside the logo,
     * and the site's own title stays what the page titles are built from.
     */
    @Test
    void config_whenTheInstanceHasSeveralSites_thenTheTabsAndTheInstanceTitleAreInTheHeaderBar()
            throws IOException {
        installTemplate();
        writeSite("""
                {"id": "deployments", "title": "Deployments", "baseUrl": "/site/deployments/",
                 "navigation": {"title": "Example Documentation", "tabs": [
                   {"label": "Architecture", "url": "/", "current": false},
                   {"label": "Deployments", "url": "/site/deployments/", "current": true}]},
                 "part": {"id": "shell", "shell": true, "carriesWholeEnvironments": true, "tree": "",
                          "environments": ["prod"]}}
                """);
        writeEnvironments("""
                {"environments": [{"id": "prod", "label": "Production", "main": true, "hasSystems": false}]}
                """);
        Files.writeString(workspace.resolve("header.js"), """
                const config = require('./docusaurus.config.js');
                const navbar = config.themeConfig.navbar;
                console.log(JSON.stringify({
                    title: config.title,
                    navbarTitle: navbar.title,
                    tabs: navbar.items.filter((item) => item.type === 'custom-siteTabs')
                        .map((item) => ({position: item.position, labels: item.tabs.map((tab) => tab.label)})),
                }));
                """, StandardCharsets.UTF_8);

        String header = node.runAndCapture(workspace, "header.js");

        assertThat(header).contains("""
                "title":"Deployments","navbarTitle":"Example Documentation\"""".strip());
        assertThat(header).contains("""
                "tabs":[{"position":"left","labels":["Architecture","Deployments"]}]""".strip());
    }

    /** Without the navigation, the header bar is what it always was: the site's title and no tabs. */
    @Test
    void config_whenThereIsNoNavigation_thenTheHeaderBarShowsTheSiteAndNoTabs() throws IOException {
        installTemplate();
        writeSite("""
                {"id": "default", "title": "Documentation", "baseUrl": "/",
                 "part": {"id": "shell", "shell": true, "carriesWholeEnvironments": true, "tree": "",
                          "environments": ["prod"]}}
                """);
        writeEnvironments("""
                {"environments": [{"id": "prod", "label": "Production", "main": true, "hasSystems": false}]}
                """);
        Files.writeString(workspace.resolve("header.js"), """
                const config = require('./docusaurus.config.js');
                console.log(JSON.stringify({navbarTitle: config.themeConfig.navbar.title,
                    types: config.themeConfig.navbar.items.map((item) => item.type)}));
                """, StandardCharsets.UTF_8);

        assertThat(node.runAndCapture(workspace, "header.js")).contains("""
                {"navbarTitle":"Documentation","types":["search","custom-environmentSwitcher"]}""".strip());
    }

    /**
     * The Explorer is a route the configuration adds, at the reserved path of every environment that imports
     * reactions and under the site's own base URL - also for a site that is not the instance's first.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            /docs/               | prod,dev | /docs/reactions/,/docs/dev/reactions/
            /docs/site/handbook/ | prod,dev | /docs/site/handbook/reactions/,/docs/site/handbook/dev/reactions/
            /docs/               | dev      | /docs/dev/reactions/
            """)
    void config_whenEnvironmentsImportReactions_thenEachOfThemHasTheExplorerRoute(
            String baseUrl, String reactionEnvironments, String expectedRoutes) throws IOException {
        installTemplate();
        writeSite("""
                {"id": "default", "title": "Documentation", "baseUrl": "%s", "reactionEnvironments": %s,
                 "part": {"id": "shell", "shell": true, "carriesWholeEnvironments": true, "tree": "",
                          "environments": ["prod", "dev"]}}
                """.formatted(baseUrl, jsonArray(reactionEnvironments)));
        writeEnvironments("""
                {"environments": [{"id": "prod", "label": "Production", "main": true, "hasSystems": false},
                                  {"id": "dev", "label": "Development", "hasSystems": false}]}
                """);
        Files.createDirectories(workspace.resolve("content/dev"));
        Files.writeString(workspace.resolve("explorer.js"), """
                const config = require('./docusaurus.config.js');
                const routes = [];
                config.plugins
                    .filter((plugin) => typeof plugin === 'function')
                    .map((plugin) => plugin())
                    .filter((plugin) => plugin.name === 'reaction-explorer-pages')
                    .forEach((plugin) => plugin.contentLoaded({actions: {addRoute: (route) => routes.push(route.path)}}));
                console.log(JSON.stringify(routes));
                """, StandardCharsets.UTF_8);

        assertThat(node.runAndCapture(workspace, "explorer.js").strip())
                .isEqualTo(jsonArray(expectedRoutes));
    }

    /**
     * The page about the documentation goes after the uploaded tree of a site without environments - after an
     * entry its authors did not number too, which no position given to the page could have put it behind.
     */
    @Test
    void config_whenTheSiteHasNoEnvironments_thenThePageAboutTheDocumentationIsLastInTheSidebar() throws IOException {
        installTemplate();
        writeSite("""
                {"id": "handbook", "title": "Handbook", "baseUrl": "/site/handbook/", "perEnvironment": false,
                 "part": {"id": "shell", "shell": true, "carriesWholeEnvironments": true, "tree": "",
                          "environments": []}}
                """);
        writeContent("environments.json", """
                {"environments": []}
                """);
        Files.createDirectories(workspace.resolve("content/" + SiteSources.SINGLE_TREE));
        Files.writeString(workspace.resolve("sidebar.js"), """
                const config = require('./docusaurus.config.js');
                const [options] = config.plugins
                    .filter((plugin) => Array.isArray(plugin))
                    .filter((plugin) => plugin[0] === '@docusaurus/plugin-content-docs')
                    .map((plugin) => plugin[1]);
                options.sidebarItemsGenerator({defaultSidebarItemsGenerator: async () => [
                    {type: 'doc', id: 'about-this-documentation'},
                    {type: 'category', label: 'Introduction', items: []},
                    {type: 'doc', id: 'glossary'},
                ]}).then((items) => console.log(JSON.stringify(items.map((item) => item.id || item.label))));
                """, StandardCharsets.UTF_8);

        assertThat(node.runAndCapture(workspace, "sidebar.js").strip())
                .isEqualTo("[\"Introduction\",\"glossary\",\"about-this-documentation\"]");
    }

    /** {@code a,b} as the JSON array {@code ["a","b"]}. */
    private static String jsonArray(String commaSeparated) {
        return Arrays.stream(commaSeparated.split(","))
                .map(each -> "\"" + each.strip() + "\"")
                .collect(Collectors.joining(",", "[", "]"));
    }

    /**
     * The deployment site's shell builds no page of a system or a Jira project: its Systems and Changes categories
     * name those parts, and the sidebar links each of them as a page to load, below the site's base URL.
     */
    @Test
    void config_whenACategoryNamesThePartsBelowIt_thenTheSidebarLinksThemAsPagesToLoad() throws IOException {
        installTemplate();
        writeSingleTreeSite("""
                "part": {"id": "shell", "shell": true, "carriesWholeEnvironments": true, "tree": "",
                         "environments": []}""", "");
        writeSidebarProbe("""
                [{type: 'category', label: 'Systems', items: [{type: 'doc', id: 'systems/index'}],
                  customProps: {partLinks: [{label: 'orders', path: '/systems/orders/'}, {label: 'shipping'}]}},
                 {type: 'category', label: 'Stages', items: []}]""");

        String sidebar = node.runAndCapture(workspace, "sidebar.js");

        assertThat(sidebar).contains("""
                "items":[{"type":"doc","id":"systems/index"},\
                {"type":"link","label":"orders","href":"pathname:///docs/site/deployments/systems/orders/"}]""");
        assertThat(sidebar).contains("""
                {"type":"category","label":"Stages","items":[]}""");
        assertThat(sidebar).describedAs("an entry with no path is left out rather than linked to undefined")
                .doesNotContain("undefined").doesNotContain("\"label\":\"shipping\",\"href\"");
    }

    /**
     * A system's part shows the fixed way out the content names - the same links in every such part, to pages the
     * shell builds - with its own pages under Systems, where they sit in the shell's tree, before Stages and
     * Changes.
     */
    @Test
    void config_whenAPartCarriesOneSubtreeAndTheSiteNamesAWayOut_thenItsPagesAreUnderTheirLink() throws IOException {
        installTemplate();
        writeSingleTreeSite("""
                "part": {"id": "system-orders", "shell": false, "carriesWholeEnvironments": false,
                         "tree": "systems/orders", "environments": []}""", """
                , "partWayOut": [{"label": "Start page", "path": "/"}, {"label": "Systems", "path": "/systems/"},
                                 {"label": "Stages", "path": "/stages/"}, {"label": "Changes", "path": "/changes/"}]""");
        Files.createDirectories(workspace.resolve("content/" + SiteSources.SINGLE_TREE + "/systems/orders"));
        writeSidebarProbe("[{type: 'doc', id: 'index'}]");

        String sidebar = node.runAndCapture(workspace, "sidebar.js");

        assertThat(sidebar).isEqualToIgnoringWhitespace("""
                [[{"type":"link","label":"Start page","href":"pathname:///docs/site/deployments/"},
                  {"type":"link","label":"Systems","href":"pathname:///docs/site/deployments/systems/"},
                  {"type":"doc","id":"index"},
                  {"type":"link","label":"Stages","href":"pathname:///docs/site/deployments/stages/"},
                  {"type":"link","label":"Changes","href":"pathname:///docs/site/deployments/changes/"}]]""");
    }

    /** A Jira project's part has its pages under Changes, the last of the way out. */
    @Test
    void config_whenAJiraProjectsPartNamesAWayOut_thenItsPagesAreUnderChanges() throws IOException {
        installTemplate();
        writeSingleTreeSite("""
                "part": {"id": "changes-ship", "shell": false, "carriesWholeEnvironments": false,
                         "tree": "changes/ship", "environments": []}""", """
                , "partWayOut": [{"label": "Start page", "path": "/"}, {"label": "Systems", "path": "/systems/"},
                                 {"label": "Stages", "path": "/stages/"}, {"label": "Changes", "path": "/changes/"}]""");
        Files.createDirectories(workspace.resolve("content/" + SiteSources.SINGLE_TREE + "/changes/ship"));
        writeSidebarProbe("[{type: 'doc', id: 'index'}]");

        String sidebar = node.runAndCapture(workspace, "sidebar.js");

        assertThat(sidebar).isEqualToIgnoringWhitespace("""
                [[{"type":"link","label":"Start page","href":"pathname:///docs/site/deployments/"},
                  {"type":"link","label":"Systems","href":"pathname:///docs/site/deployments/systems/"},
                  {"type":"link","label":"Stages","href":"pathname:///docs/site/deployments/stages/"},
                  {"type":"link","label":"Changes","href":"pathname:///docs/site/deployments/changes/"},
                  {"type":"doc","id":"index"}]]""");
    }

    /**
     * A content whose pages have no diagram builds without PlantUML, Mermaid and the reaction views, and keeps the
     * remark plugins of what it does show - the details, tables and cell tones - and the broken-link check.
     */
    @Test
    void config_whenTheContentNeedsNoDiagramPlugins_thenPlantUmlMermaidAndTheReactionViewsAreLeftOut()
            throws IOException {
        installTemplate();
        writeSingleTreeSite("""
                "part": {"id": "shell", "shell": true, "carriesWholeEnvironments": true, "tree": "",
                         "environments": []}""", """
                , "diagramPlugins": false""");
        writePluginProbe();

        assertThat(node.runAndCapture(workspace, "plugins.js")).isEqualToIgnoringWhitespace("""
                {"plugins":["search-page","@docusaurus/plugin-content-docs"],"themes":[],"mermaid":false,
                 "mermaidTheme":false,"reactionView":false,"cellTone":true,"details":true,
                 "onBrokenLinks":"throw"}""");
    }

    /**
     * A content whose pages are tables takes the whole width beside the sidebar: the template adds its wide
     * stylesheet. Every other site keeps the theme's reading width.
     */
    @Test
    void config_whenTheContentAsksForTheWholeWidth_thenTheWideStylesheetIsAdded() throws IOException {
        installTemplate();
        writeSingleTreeSite("""
                "part": {"id": "shell", "shell": true, "carriesWholeEnvironments": true, "tree": "",
                         "environments": []}""", """
                , "wideContent": true""");
        writeStylesheetProbe();

        assertThat(node.runAndCapture(workspace, "styles.js").strip())
                .isEqualTo("[\"custom.css\",\"jeap.css\",\"wide.css\"]");
    }

    @Test
    void config_whenTheContentSaysNothingAboutTheWidth_thenTheThemesReadingWidthStays() throws IOException {
        installTemplate();
        writeSingleTreeSite("""
                "part": {"id": "shell", "shell": true, "carriesWholeEnvironments": true, "tree": "",
                         "environments": []}""", "");
        writeStylesheetProbe();

        assertThat(node.runAndCapture(workspace, "styles.js").strip())
                .isEqualTo("[\"custom.css\",\"jeap.css\"]");
    }

    /** Every other site builds with them, as it always did. */
    @Test
    void config_whenTheContentSaysNothingAboutDiagramPlugins_thenTheyAreThere() throws IOException {
        installTemplate();
        writeSingleTreeSite("""
                "part": {"id": "shell", "shell": true, "carriesWholeEnvironments": true, "tree": "",
                         "environments": []}""", "");
        writePluginProbe();

        assertThat(node.runAndCapture(workspace, "plugins.js")).isEqualToIgnoringWhitespace("""
                {"plugins":["@matfsw/docusaurus-plantuml-plugin","search-page","@docusaurus/plugin-content-docs"],
                 "themes":["@docusaurus/theme-mermaid"],"mermaid":true,"mermaidTheme":true,"reactionView":true,
                 "cellTone":true,"details":true,"onBrokenLinks":"throw"}""");
    }

    /** A site without environments, as the deployment site is, with the given part and further keys. */
    private void writeSingleTreeSite(String part, String more) throws IOException {
        writeSite("""
                {"id": "deployments", "title": "Deployments", "baseUrl": "/docs/site/deployments/",
                 "perEnvironment": false, %s%s}
                """.formatted(part, more));
        writeContent("environments.json", """
                {"environments": []}
                """);
        Files.createDirectories(workspace.resolve("content/" + SiteSources.SINGLE_TREE));
    }

    /** Prints the sidebar of each docs instance, with the given items standing in for the generated ones. */
    private void writeSidebarProbe(String generatedItems) throws IOException {
        Files.writeString(workspace.resolve("sidebar.js"), """
                const config = require('./docusaurus.config.js');
                const docs = config.plugins
                    .filter((plugin) => Array.isArray(plugin))
                    .filter((plugin) => plugin[0] === '@docusaurus/plugin-content-docs')
                    .map((plugin) => plugin[1]);
                Promise.all(docs.map((options) => options.sidebarItemsGenerator({
                    defaultSidebarItemsGenerator: async () => %s,
                    docs: [],
                }))).then((items) => console.log(JSON.stringify(items)));
                """.formatted(generatedItems), StandardCharsets.UTF_8);
    }

    /** Prints the file names of the stylesheets the classic preset is given. */
    private void writeStylesheetProbe() throws IOException {
        Files.writeString(workspace.resolve("styles.js"), """
                const path = require('path');
                const config = require('./docusaurus.config.js');
                const classic = config.presets.find((preset) => preset[0] === 'classic')[1];
                console.log(JSON.stringify(classic.theme.customCss.map((file) => path.basename(file))));
                """, StandardCharsets.UTF_8);
    }

    /** Prints the plugins and themes a build registers, and which of the remark plugins its docs run. */
    private void writePluginProbe() throws IOException {
        Files.writeString(workspace.resolve("plugins.js"), """
                const config = require('./docusaurus.config.js');
                const docs = config.plugins.find((plugin) => Array.isArray(plugin)
                    && plugin[0] === '@docusaurus/plugin-content-docs')[1];
                const remark = docs.beforeDefaultRemarkPlugins;
                console.log(JSON.stringify({
                    plugins: config.plugins.map((plugin) => (Array.isArray(plugin) ? plugin[0] : plugin().name)),
                    themes: config.themes,
                    mermaid: config.markdown.mermaid,
                    mermaidTheme: 'mermaid' in config.themeConfig,
                    reactionView: remark.includes(require('./plugins/remark-reaction-view')),
                    cellTone: remark.includes(require('./plugins/remark-cell-tone')),
                    details: remark.includes(require('./plugins/remark-details')),
                    onBrokenLinks: config.onBrokenLinks,
                }));
                """, StandardCharsets.UTF_8);
    }

    /**
     * The template as a build installs it, a stub of the one package its configuration imports, and a script
     * that loads the configuration and prints the sidebar it built.
     */
    private void installTemplate() throws IOException {
        new SiteTemplate().installInto(workspace);
        Path prismThemes = workspace.resolve("node_modules/prism-react-renderer");
        Files.createDirectories(prismThemes);
        Files.writeString(prismThemes.resolve("package.json"), "{\"main\": \"index.js\"}",
                StandardCharsets.UTF_8);
        Files.writeString(prismThemes.resolve("index.js"),
                "module.exports = {themes: {github: {}, dracula: {}}};", StandardCharsets.UTF_8);
        // The items of one environment's sidebar, with the default generator standing in for Docusaurus':
        // what the configuration adds to them is the systems of the landscape.
        Files.writeString(workspace.resolve("probe.js"), """
                const config = require('./docusaurus.config.js');
                const docs = config.plugins
                    .filter((plugin) => Array.isArray(plugin))
                    .filter((plugin) => plugin[0] === '@docusaurus/plugin-content-docs')
                    .map((plugin) => plugin[1]);
                const category = {type: 'category', customProps: {systemsIndex: true}, items: []};
                Promise.all(docs.map((options) => options.sidebarItemsGenerator({
                    defaultSidebarItemsGenerator: async () => [category],
                }))).then((items) => console.log(JSON.stringify(items)));
                """, StandardCharsets.UTF_8);
    }

    private void writeSite(String json) throws IOException {
        writeContent("site.json", json);
    }

    /** The environments, and the tree of the one they name - a docs instance reads a directory. */
    private void writeEnvironments(String json) throws IOException {
        writeContent("environments.json", json);
        Files.createDirectories(workspace.resolve("content/prod"));
    }

    private void writeContent(String name, String json) throws IOException {
        Path content = workspace.resolve("content");
        Files.createDirectories(content);
        Files.writeString(content.resolve(name), json, StandardCharsets.UTF_8);
    }
}
