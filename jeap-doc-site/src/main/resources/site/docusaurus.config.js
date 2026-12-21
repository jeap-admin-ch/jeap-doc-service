// @ts-check
/**
 * The Docusaurus application of the jEAP Doc Service.
 *
 * Nothing in this file is written by hand for a particular documentation site. Everything that differs between
 * one site and the next is read from two files the site generator writes into `content/` before the build:
 *
 *   content/site.json          which site this is - title, tagline, colour scheme, logo, url and base url
 *   content/environments.json  the environments of that site, one of which is `main` and one `latest` - or
 *                              none, for a site without environments
 *
 * The site generator owns `content/` and nothing else; this file and everything beside it are copied over the
 * workspace afterwards, so generated content can never replace part of the application.
 */
const fs = require('node:fs');
const path = require('node:path');
const {themes: prismThemes} = require('prism-react-renderer');

const CONTENT_DIR = path.join(__dirname, 'content');

/** Reads one of the two files the generator writes, with a message that says what was expected where. */
function readGenerated(name) {
    const file = path.join(CONTENT_DIR, name);
    if (!fs.existsSync(file)) {
        throw new Error(
            `${name} is missing in ${CONTENT_DIR}. The site generator writes it before the build; when running ` +
            `this application by hand, the fixture under src/main/resources/site/content is what it stands in for.`);
    }
    return JSON.parse(fs.readFileSync(file, 'utf8'));
}

const site = readGenerated('site.json');
const {environments} = readGenerated('environments.json');

/**
 * Whether the site has a tree per environment. The generator writes `perEnvironment: false` for a site that is
 * one tree, and nothing for any other site.
 */
const perEnvironment = site.perEnvironment !== false;
const reactionEnvironments = perEnvironment ? (site.reactionEnvironments || []) : [];
const hasReactions = reactionEnvironments.length > 0;

/**
 * Whether this build registers the diagram plugins: PlantUML, Mermaid and the reaction views. A content writer
 * whose pages have none of them writes `diagramPlugins: false`, which lowers the fixed cost of each of its builds;
 * every other site has them, as it always had. The components the template draws itself - the version flow, the
 * deployment details, the cell tones - are no such plugin and stay.
 */
const diagramPlugins = site.diagramPlugins !== false;

/**
 * Whether the pages take the whole width beside the sidebar (`src/css/wide.css`) rather than the theme's reading
 * width. A content writer whose pages are tables writes `wideContent: true`; every other site keeps the theme's.
 */
const wideContent = site.wideContent === true;

if (perEnvironment && !environments.some((environment) => environment.main)) {
    throw new Error('No environment is marked as the main one; the site generator guarantees exactly one.');
}

/**
 * The one tree of a site without environments, in the shape the docs options read: served at the site root,
 * like a main environment, from `content/tree`. It is not an environment and is offered nowhere as one.
 */
const SINGLE_TREE = {id: 'tree', main: true, hasSystems: false};

/** `/dev`, and the empty string for the environment served at the site root. */
const routePrefixOf = (environment) => (environment.main ? '' : `/${environment.id}`);

/**
 * Which part of the site this build is.
 *
 * A site is published as several Docusaurus builds - a part per system, and a shell part for the site's own
 * pages - and each of them mounts its content where that content belongs in the site's URLs. The generator
 * writes this into `site.json`; the fallback is one part carrying the whole site, which is what `npm start`
 * runs against the fixture.
 */
const part = site.part || {
    id: 'shell',
    shell: true,
    carriesWholeEnvironments: true,
    tree: '',
    environments: perEnvironment ? environments.map((environment) => environment.id) : [],
};

if (!Array.isArray(part.environments)) {
    // A TypeError is exactly what this guard replaces: unguarded, the read throws one out of the middle of
    // the configuration and names the field only by the line it threw on - see DocusaurusConfigTest.
    throw new Error( // NOSONAR
        `site.json describes the part ${part.id} without part.environments. The site generator writes that ` +
        `array; it says which of the site's environments this part carries.`);
}

// Guarded rather than defaulted: a missing boolean reads as false, and this one decides whether the navbar,
// the footer and the sidebar treat the site's own pages as routes of this build. False where it should be true
// builds a shell whose sidebar lists no system and whose own links all leave the check - a wrong site that
// nothing fails on.
if (typeof part.carriesWholeEnvironments !== 'boolean') {
    // A TypeError is exactly what this guard replaces: unguarded, the read throws one out of the middle of
    // the configuration and names the field only by the line it threw on - see DocusaurusConfigTest.
    throw new Error( // NOSONAR
        `site.json describes the part ${part.id} without part.carriesWholeEnvironments. The site generator ` +
        `writes that flag; it says whether this part wrote the site's own pages.`);
}

/** The path within an environment's tree that this part carries: '' for a whole tree. */
const partTree = part.tree ? `/${part.tree}` : '';

/**
 * The environments this part actually has content for. The switcher still offers every one of them. On a site
 * without environments it is the one tree.
 *
 * Filtered by whether the generator wrote anything, and not only by what the part carries: an environment
 * that reads no architecture model has no tree at all, and a system that is not deployed on a stage has none
 * in that stage's tree. A docs plugin instance pointed at a directory that is not there is a build that fails
 * for a legitimate state of the landscape.
 */
const carriedEnvironments = (perEnvironment
    ? environments.filter((environment) => part.environments.includes(environment.id))
    : [SINGLE_TREE])
    .filter((environment) => fs.existsSync(path.join(CONTENT_DIR, environment.id + partTree)));
if (carriedEnvironments.length === 0) {
    throw new Error(perEnvironment
        ? `The part ${part.id} has no content: none of the environments it carries (${part.environments}) has a ` +
          `directory ${partTree || '/'} under ${CONTENT_DIR}. The site generator writes them before the build.`
        : `The part ${part.id} has no content: the site has no environments and ${CONTENT_DIR} has no ` +
          `directory ${SINGLE_TREE.id}${partTree}. The site generator writes it before the build.`);
}

/**
 * A link to a page of the site that this part may not own.
 *
 * Docusaurus checks every link against the routes of its own build, and with `onBrokenLinks: 'throw'` a link
 * into another part's routes would fail the build. `pathname://` renders a plain anchor and leaves the check,
 * which is what the environment switcher has always done. A part that carries whole environment trees is the
 * one that writes these pages, so there the links stay checked - and that is where a broken one would be a
 * defect. Asked as `carriesWholeEnvironments` rather than as `shell`: what matters is whether this build wrote
 * them, which is the same condition the generator writes them under, and the two coincide only for a partition
 * whose parts are systems.
 */
function siteLink(label, path) {
    return part.carriesWholeEnvironments
        ? {label, to: path}
        // target: '_self' because `pathname://` is a protocol and Docusaurus reads any protocol as "not this
        // site", adding target="_blank" - so a footer link to another part of the same site opened a new tab.
        // The footer's link item passes an item's own extra keys through to Link, so this is enough there.
        : {label, href: `pathname://${site.baseUrl.replace(/\/$/, '')}${path}`, target: '_self'};
}

/**
 * Sidebar links to pages another part of the site builds, from `{label, path}` entries the generator wrote: a
 * path of the site, resolved against its base URL and the environment's prefix, and loaded as a page, since
 * the router of this build knows none of them.
 *
 * An entry missing either half would become a link labelled `undefined` or an href ending in it, and
 * `pathname://` is outside the broken-link check - so no build would ever say so. Such an entry is left out.
 */
function partLinksOf(environment, entries) {
    return (Array.isArray(entries) ? entries : [])
        .filter((entry) => entry && typeof entry.label === 'string' && typeof entry.path === 'string')
        .map((entry) => ({
            type: 'link',
            label: entry.label,
            href: `pathname://${site.baseUrl.replace(/\/$/, '')}${routePrefixOf(environment)}${entry.path}`,
        }));
}

/**
 * The way out of a part that carries one subtree of the site.
 *
 * Where the content names one in `site.partWayOut` - the same fixed links for every part, so that no part's
 * content moves for it - it is those: the deployment site's start page, systems, stages and changes.
 * Otherwise it is a link back to the systems index of the environment the reader is in.
 *
 * <b>Per environment, and not once for the part.</b> `sidebars.js` is one module shared by every docs
 * instance of a part, so a sidebar built there cannot know which environment a reader is browsing: someone in
 * the dev tree of a system clicked "All systems" and landed in the main environment's index, which is exactly
 * the failure `plugins/remark-env-links` exists to prevent. Here the environment is in scope.
 *
 * Only where that environment has a systems index at all. The part carrying whole environment trees writes one
 * when the environment's landscape has a system in it, and `pathname://` is outside `onBrokenLinks`, so a link
 * to one nobody wrote is a 404 no build could have caught.
 */
function escapePointOf(environment) {
    if (part.carriesWholeEnvironments) {
        return [];
    }
    if (Array.isArray(site.partWayOut)) {
        return partLinksOf(environment, site.partWayOut);
    }
    if (!environment.hasSystems) {
        return [];
    }
    return [{
        type: 'link',
        label: 'All systems',
        href: `pathname://${site.baseUrl.replace(/\/$/, '')}${routePrefixOf(environment)}/systems/`,
    }];
}

/**
 * The sidebar of a part that carries one subtree: its own pages below the way-out link they belong under.
 *
 * That is the link with the longest path above the part's subtree - `/systems/` for `/systems/orders/`,
 * `/changes/` for `/changes/ship/` - so a system's overview, history and components sit under Systems, before
 * Stages and Changes, as they sit in the shell's tree. Where no link is above the subtree, the part's pages come
 * after the way out. Derived from the links and the part alone, so it moves no part's content.
 */
function withTheWayOut(environment, items) {
    const wayOut = escapePointOf(environment);
    const subtree = `pathname://${site.baseUrl.replace(/\/$/, '')}${routePrefixOf(environment)}/${part.tree}/`;
    let parent = -1;
    wayOut.forEach((link, index) => {
        if (subtree.startsWith(link.href) && (parent < 0 || link.href.length > wayOut[parent].href.length)) {
            parent = index;
        }
    });
    return [...wayOut.slice(0, parent + 1), ...items, ...wayOut.slice(parent + 1)];
}

/**
 * One sidebar link per system of an environment, for the shell part's own sidebar.
 *
 * A reader landing on the root page sees the site's own pages and a "Systems" category holding nothing but
 * its own index - because **every system is built as a part of its own**, so its pages are in no tree this
 * build can see. The generator therefore names them in `environments.json`, and they are hung here as
 * unchecked links, the way the escape point out of a part is.
 */
function systemLinksOf(environment) {
    return partLinksOf(environment, environment.systems);
}

/**
 * The sidebar of a part, with the systems listed after the systems index.
 *
 * Only a part carrying whole environment trees has one. A part that carries a single system has no systems
 * index in its tree at all, and its way out is `escapePointOf`.
 *
 * **Found by the custom property the generator writes into its `_category_.json`**, not by its label - a
 * label is exactly what someone changes. The category holds only its own index page, so what is added to it
 * is everything under it.
 */
function withSystemsListed(environment, items) {
    if (!part.carriesWholeEnvironments) {
        return items;
    }
    const links = systemLinksOf(environment);
    if (links.length === 0) {
        return items;
    }
    return items.map((item) => (item.type === 'category' && item.customProps?.systemsIndex
        ? {...item, collapsed: false, items: [...item.items, ...links]}
        : item));
}

/**
 * The categories that name the parts below them, with those parts listed after the category's own pages.
 *
 * The deployment site's shell writes its Systems and Changes categories with `customProps.partLinks`: every
 * system and every Jira project is a part of its own, so their pages are in no tree this build can see.
 */
function withPartsListed(environment, items) {
    return items.map((item) => {
        if (item.type !== 'category' || !Array.isArray(item.customProps?.partLinks)) {
            return item;
        }
        return {...item, items: [...item.items, ...partLinksOf(environment, item.customProps.partLinks)]};
    });
}

/**
 * The page about the documentation goes after the tree of a site without environments. That tree is an upload's,
 * and orders its entries by number only where its authors numbered them - an entry without one has no position,
 * and Docusaurus puts it after every entry that has one, so no position given to the page could put it last.
 */
function withTheAboutPageLast(items) {
    if (perEnvironment) {
        return items;
    }
    const isTheAboutPage = (item) => item.type === 'doc' && item.id === 'about-this-documentation';
    return [...items.filter((item) => !isTheAboutPage(item)), ...items.filter(isTheAboutPage)];
}

/**
 * The sidebar without the pages that ask to be left out of it (`doc_sidebar: hidden`): the one details page of the
 * deployment site, which shows the sidebar - `displayed_sidebar` - without an entry of its own. By the page's
 * front matter rather than by its id, so that no page name is known here.
 */
function withoutHiddenPages(items, docs) {
    const hidden = new Set((docs || [])
        .filter((doc) => doc.frontMatter && doc.frontMatter.doc_sidebar === 'hidden')
        .map((doc) => doc.id));
    if (hidden.size === 0) {
        return items;
    }
    const keep = (list) => list
        .filter((item) => !(item.type === 'doc' && hidden.has(item.id)))
        .map((item) => (item.type === 'category' && Array.isArray(item.items) ? {...item, items: keep(item.items)} : item));
    return keep(items);
}

/**
 * The documentation options of one environment of this part. Every environment is a docs plugin instance
 * reading its own composed tree: they are peers, and the main environment is served at the site root so its
 * URLs stay stable.
 */
function docsOptions(environment) {
    return {
        id: environment.id,
        path: `content/${environment.id}${partTree}`,
        // Where this part's content belongs in the site's URLs: the environment's own prefix, and below it the
        // subtree the part carries. A part per system is mounted at /dev/systems/orders, and its pages then
        // have the URLs they would have had in a site built whole.
        routeBasePath: `${routePrefixOf(environment)}${partTree}` || '/',
        // Relative, like every path below: Docusaurus resolves them against the site directory. An absolute
        // path would name the build's workspace, and the config is bundled into main.js - see clientModules.
        sidebarPath: './sidebars.js',
        breadcrumbs: true,
        // The trees are generated, so "last updated" would say when the generator ran rather than when anyone
        // changed anything. Pages carry their own provenance instead.
        showLastUpdateTime: false,
        editUrl: undefined,
        // Before Docusaurus' own remark plugins, not after them. Its `resolveMarkdownLinks` rewrites a relative
        // `./other.md` into the resolved permalink, which already carries the route base path - prefixing that a
        // second time would produce /dev/dev/other and fail the build, since onBrokenLinks is 'throw'.
        beforeDefaultRemarkPlugins: [
            [require('./plugins/remark-env-links'), {prefix: routePrefixOf(environment)}],
            // Raw HTML in a page is shown as text, never passed through. Uploaded pages are read as CommonMark
            // and would otherwise reach the reader as markup - a script tag among it.
            require('./plugins/remark-escape-raw-html'),
            // A fold, from a directive rather than from raw HTML - see the plugin.
            require('./plugins/remark-details'),
            // A table whose first cell spans rows and whose cells may hold folds - see the plugin.
            require('./plugins/remark-grouped-table'),
            ...(diagramPlugins ? [require('./plugins/remark-reaction-view')] : []),
            // A note raised above the line, such as the pact beside a caller - see the plugin.
            require('./plugins/remark-superscript'),
            // A bullet list inside a table cell, from a directive - see the plugin.
            require('./plugins/remark-cell-list'),
            // A table cell with a background tone, from a directive - see the plugin.
            require('./plugins/remark-cell-tone'),
        ],
        // The folder layout the generator writes is the information architecture, so the items themselves are
        // the default generator's - what is added is the way out of a part, which needs this environment.
        sidebarItemsGenerator: async ({defaultSidebarItemsGenerator, ...args}) => withTheWayOut(environment,
            withTheAboutPageLast(withPartsListed(environment, withSystemsListed(environment,
                withoutHiddenPages(await defaultSidebarItemsGenerator(args), args.docs))))),
    };
}

const colorScheme = site.colorScheme || 'jeap';

/**
 * The header bar of an instance with several sites, or a title of its own: that title beside the logo on every
 * site, and a tab per site. The generator writes it only then, so a single site keeps the header it had.
 */
const navigation = site.navigation || null;
const siteTabs = navigation && Array.isArray(navigation.tabs) && navigation.tabs.length > 1 ? navigation.tabs : [];

/** The version the footer names after the service, where the build could read it. */
const service = site.serviceVersion ? ` ${site.serviceVersion}` : '';

/**
 * The footer link groups. `to` links are internal and get the site's base URL prepended, so they resolve into
 * the main environment served at the site root; the Sites group crosses base URLs and uses absolute `href`s the
 * generator computed. The Sites group is left out when the generator named no sites (an older fixture).
 */
const footerLinks = [
    {
        title: 'Documentation',
        items: [
            siteLink('Root Page', '/'),
            // Only when the main environment has a systems page - a footer link to one that was not written
            // fails the whole build, since onBrokenLinks is 'throw'.
            ...(site.hasSystems ? [siteLink('Systems', '/systems/')] : []),
            ...(hasReactions ? [{label: 'Reaction Graph Explorer', href: `pathname://${site.baseUrl}`, className: 'jeap-explorer-link'}] : []),
            // Unconditional: unlike the systems tree, this page is written into every environment tree of
            // every site, so the link can never point at a page nobody wrote.
            siteLink('About This Documentation', '/about-this-documentation/'),
        ],
    },
    ...(Array.isArray(site.sites) && site.sites.length > 1
        // Shown only when this instance serves more than one site; the list includes the current site on
        // purpose, so a single-site instance would otherwise get a group linking only to itself.
        ? [{
            title: 'Sites',
            items: site.sites.map((each) => ({label: each.title, href: each.url})),
        }]
        : []),
    // One link per environment, to its own root. Every environment has a root page, so these never break -
    // and they are the shell part's pages, so a part that is not the shell links them without the check.
    ...(perEnvironment
        ? [{
            title: 'Environments',
            items: [...environments]
                .sort((one, other) => (one.order || 0) - (other.order || 0))
                .map((environment) => siteLink(environment.label, `${routePrefixOf(environment)}/`)),
        }]
        : []),
];

/**
 * The page at `/search`, added as a route rather than as a file.
 *
 * The preset has `pages: false` - every page of this site is generated content - so the one page the
 * application brings itself is registered here. It exists in the shell part only: it is a page of the site
 * rather than of a system, and two parts writing it would give the site two of them.
 */
function searchPage() {
    return {
        name: 'search-page',
        contentLoaded({actions}) {
            actions.addRoute({
                path: `${site.baseUrl.replace(/\/$/, '')}/search`,
                component: '@site/src/components/SearchPage/index.js',
                exact: true,
            });
        },
    };
}

/** The explorer shares the shell's environment graph; system parts link across builds. */
function reactionExplorerPages() {
    return {
        name: 'reaction-explorer-pages',
        contentLoaded({actions}) {
            for (const environment of environments.filter(each => part.environments.includes(each.id) && reactionEnvironments.includes(each.id))) {
                actions.addRoute({
                    path: `${site.baseUrl.replace(/\/$/, '')}${routePrefixOf(environment)}/reactions/`,
                    component: '@site/src/components/ReactionExplorer/index.js',
                    exact: true,
                });
            }
        },
    };
}

/** @type {import('@docusaurus/types').Config} */
const config = {
    title: site.title,
    tagline: site.tagline || undefined,
    favicon: site.favicon || 'img/favicon.svg',

    url: site.url,
    baseUrl: site.baseUrl,
    // displayTimeZone only where a content writer names one: the deployment site's details page writes its
    // times in the browser, in the zone of the generated pages.
    // excerptEnvironments: the deployment excerpt's columns, in this site's order and with its labels. Read from
    // environments.json, which every build writes, so a page's content does not change for it.
    customFields: {docSite: site.id, reactionEnvironments,
        excerptEnvironments: perEnvironment
            ? environments.map(({id, label, order, main}) => ({id, label: label || id, order, main: !!main}))
            : [],
        ...(site.displayTimeZone ? {displayTimeZone: site.displayTimeZone} : {})},

    // Every route is emitted as <route>/index.html. The doc service serves the site from object storage and
    // resolves a directory to its index.html, so the two have to agree.
    trailingSlash: true,

    // A generated site with a dead link is a bug in the generator, and the build is the only place that will
    // ever notice it.
    onBrokenLinks: 'throw',
    onDuplicateRoutes: 'throw',

    // Anchors are not checked: the check does not hold together with the diagram plugin, which rewrites the
    // pages it renders. Left off rather than at 'warn', because a check that cries wolf on every build of a
    // page with a diagram on it is worse than no check - it teaches the reader to skip the build output. Links
    // between pages are still thrown on, and that is the half that costs a reader a dead end.
    onBrokenAnchors: 'ignore',

    // Docusaurus Faster, flag by flag rather than `faster: true`.
    //
    // `v4: true` implies `v4.fasterByDefault`, and Docusaurus then switches on every faster flag that is left
    // undefined - so the list has to stay complete. **A Docusaurus upgrade has to be checked against
    // DEFAULT_FASTER_CONFIG in @docusaurus/core/lib/server/configValidation.js**: a flag added in a later
    // version would arrive switched on, which is how the memory of a build changes without anyone deciding it.
    //
    // What Rspack costs: its memory is native and sits outside the Node heap, so
    // `jeap.doc.build.max-node-memory` (NODE_OPTIONS=--max-old-space-size) bounds the JS side of a build - MDX,
    // the plugin lifecycle, the static generation when it runs in-process - and not the bundle phase. The
    // container's limit is the only bound on that, and the `[site generator memory]` lines the doc service logs
    // while it builds are what a container is sized from.
    future: {
        v4: true,
        faster: {
            // Native, and the work leaves the Node heap: SWC instead of Babel and Terser, Lightning CSS
            // instead of cssnano. The HTML minimizer also strips attribute quotes, which is why every
            // assertion on generated HTML has to tolerate both forms. `jeap.doc.build.minify: false` (tests only)
            // runs the build with --no-minify, which skips the JS and CSS minimizers and keeps the HTML one.
            swcJsLoader: true,
            swcJsMinimizer: true,
            swcHtmlMinimizer: true,
            lightningCssMinimizer: true,
            // Compiles each page once for both environments instead of twice. It holds the compiled output
            // for the second consumer, so it is the first flag to turn off if the [PERF] lines show the MDX
            // phase retaining more heap than the container has room for.
            mdxCrossCompilerCache: true,
            // The bundler, and the reason for all of it: several times faster than webpack on a large site.
            rspackBundler: true,
            // Off: it needs ./node_modules/.cache kept between builds, and there is nothing to keep. Every
            // build gets a fresh workspace that is discarded afterwards, and node_modules is a symlink to the
            // image's read-only toolchain, so the cache could not be written even once. A cache directory
            // outside node_modules would not help either: the cache version hashes the theme aliases, which are
            // absolute paths into the workspace, so a build in another workspace finds nothing it may reuse.
            rspackPersistentCache: false,
            // Off unless an instance asks for it - `jeap.doc.build.ssg-worker-threads`. Each worker thread is
            // its own V8 isolate with its own heap, and --max-old-space-size bounds an isolate rather than the
            // process, so a pool of them multiplies what one build may hold. It needs
            // `v4.removeLegacyPostBuildHeadAttribute`, which `v4: true` above already gives.
            ssgWorkerThreads: site.ssgWorkerThreads === true,
            // Off: a build workspace is a plain directory with no repository in it, and the docs are generated
            // with `showLastUpdateTime: false`. There is no history to read eagerly.
            gitEagerVcs: false,
        },
    },

    i18n: {
        defaultLocale: 'en',
        locales: ['en'],
    },

    markdown: {
        // Every source file is read as CommonMark, whatever its extension. Not 'detect', which is the default
        // and would still compile a `.mdx` file as MDX: MDX is a programming language, and documentation the
        // doc service did not write itself is not trusted with one.
        format: 'md',
        // Only with the theme below, which draws what this turns a ```mermaid fence into.
        mermaid: diagramPlugins,
        hooks: {
            onBrokenMarkdownLinks: 'throw',
            onBrokenMarkdownImages: 'throw',
        },
    },

    // The generator's own static files - a site's logo and favicon - land in content/static and are copied to
    // the site root like static/. They sit under branding/ there rather than under img/: the copy does not
    // overwrite, so anything named like a file the template already ships would be skipped without a word.
    staticDirectories: ['static', 'content/static'],

    plugins: [
        // Renders ```plantuml and ```dot fences in the reader's browser - no PlantUML server, no images.
        //
        // Keep the existing 2 MB allowance for uploaded DOT diagrams. Reaction views use their own renderer.
        ...(diagramPlugins ? [['@matfsw/docusaurus-plantuml-plugin', {graphviz: {maxSourceBytes: 2_000_000}}]] : []),
        // The full search results, at the site root - which only the shell part owns. Every other part links
        // it the way it links the front page, unchecked, and a part that added a /search of its own would
        // give the site two.
        ...(part.shell ? [searchPage] : []),
        ...(diagramPlugins && hasReactions && part.carriesWholeEnvironments ? [reactionExplorerPages] : []),
        // One docs instance per environment this part carries. All of them are plugin instances and none is
        // the preset's: a part may carry any set of environments, and the preset's instance would be a
        // special case among them that has to be picked and named.
        ...carriedEnvironments
            .map((environment) => ['@docusaurus/plugin-content-docs', docsOptions(environment)]),
    ],

    themes: diagramPlugins ? ['@docusaurus/theme-mermaid'] : [],

    presets: [
        [
            'classic',
            /** @type {import('@docusaurus/preset-classic').Options} */
            ({
                // Docs-only, and every docs instance is a plugin of its own above - see the plugins list.
                docs: false,
                blog: false,
                pages: false,
                theme: {
                    customCss: [
                        './src/css/custom.css',
                        `./src/css/schemes/${colorScheme}.css`,
                        ...(wideContent ? ['./src/css/wide.css'] : []),
                    ],
                },
                // No sitemap. A site is built one part at a time and the plugin writes `sitemap.xml` at the
                // root of the build that ran, so every part emitted one of its own and only the shell's was
                // ever served - a sitemap naming the environment root pages, the systems index and the about
                // pages, and none of the documentation. A shell-only sitemap that claims to be the site's is
                // worse than none, and the alternative is a sitemap index the shell would have to write from
                // what the other parts emitted, which is machinery for a crawler hint.
                sitemap: false,
            }),
        ],
    ],

    // All the JavaScript of this site lives in the template rather than in generated content. The first two fill
    // in the page describing the documentation, what the run cost and the live status; the third makes every
    // table of every page sortable, and filterable above 15 rows.
    //
    // Relative paths, not require.resolve: Docusaurus resolves them against the site directory, and it bundles
    // this whole config into main.js. An absolute path names the build's workspace, which differs per build, so
    // every build published a new main.js of half a megabyte for unchanged code.
    clientModules: [
        './src/clientModules/publicationNumbers.js',
        './src/clientModules/liveStatus.js',
        './src/clientModules/tableControls.js',
    ],
    themeConfig:
    /** @type {import('@docusaurus/preset-classic').ThemeConfig} */
        ({
            colorMode: {
                defaultMode: 'light',
                respectPrefersColorScheme: true,
            },
            docs: {
                sidebar: {
                    hideable: true,
                    // The sidebar shows the path to the open page and little else: every generated category
                    // starts closed, and opening one closes its siblings.
                    autoCollapseCategories: true,
                },
            },
            navbar: {
                // The instance's title, where there is one. The page titles in the browser keep naming the site,
                // because they are built from the site's own title above.
                title: navigation ? navigation.title : site.title,
                logo: {
                    alt: navigation ? navigation.title : site.title,
                    // The site's front page belongs to the part that carries whole environment trees; every
                    // other part links it unchecked. With target, or the logo of a system's part opens the
                    // front page in a new tab - the navbar logo takes one of its own, which Logo passes to Link.
                    ...(part.carriesWholeEnvironments ? {} : {href: `pathname://${site.baseUrl}`, target: '_self'}),
                    src: site.logo || 'img/logo.svg',
                    width: 28,
                    height: 28,
                },
                items: [
                    ...(siteTabs.length > 0 ? [{type: 'custom-siteTabs', position: 'left', tabs: siteTabs}] : []),
                    // Before the switcher, and placed by an item rather than left to the theme: the classic
                    // theme renders `@theme/SearchBar` itself when no search item is present, and the two
                    // paths put it in different places.
                    {type: 'search', position: 'right'},
                    ...(hasReactions ? [{type: 'custom-reactionExplorer', position: 'right'}] : []),
                    ...(perEnvironment ? [{type: 'custom-environmentSwitcher', position: 'right'}] : []),
                ],
            },
            footer: {
                style: 'light',
                links: footerLinks,
                // The generator hands the readable form of the timestamp over ready-made, so that the date
                // format has one definition rather than one here and one on every generated page. The version
                // is left out where the build could not read it.
                copyright: site.generatedAtDisplay
                    ? `Generated by the jEAP Doc Service${service} on ${site.generatedAtDisplay}.`
                    : `Generated by the jEAP Doc Service${service}.`,
            },
            prism: {
                theme: prismThemes.github,
                darkTheme: prismThemes.dracula,
                additionalLanguages: ['bash', 'json', 'yaml', 'java', 'sql'],
            },
            ...(diagramPlugins ? {mermaid: {theme: {light: 'neutral', dark: 'dark'}}} : {}),
            tableOfContents: {
                minHeadingLevel: 2,
                maxHeadingLevel: 3,
            },
        }),
};

module.exports = config;
