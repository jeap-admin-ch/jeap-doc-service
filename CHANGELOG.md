# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/), and this project adheres
to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [8.8.0] - 2026-12-31

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 44.6.1 → 44.7.0 (minor)
- **serialize-javascript**: 7.1.6 → 7.1.7 (patch)

## [8.7.1] - 2026-12-30

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 44.6.0 → 44.6.1 (patch)

## [8.7.0] - 2026-12-30

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 44.5.0 → 44.6.0 (minor)

## [8.6.0] - 2026-12-30

### Fixed
- Serving: when the cached publication of a site expires under load, one request reads it again and the others are
  served the earlier read, instead of each asking the database. A failed read keeps the earlier one serving.
- Serving: the published build of each part is now read from a table with one row per part, instead of being
  searched for among every succeeded build in the history. The transaction that records a build's success writes
  that row. **Stop all instances before deploying this version:** an instance of an earlier version records a
  success without that row, and the part would go on serving its previous build. To roll back to 8.5.1, drop the
  table `documentation_published_part` and remove the `1.18.0` row from `flyway_schema_history` first.

## [8.5.1] - 2026-12-30

### Security
- **ws**: 7.5.14 → 7.5.16 and 8.23.0 → 8.23.4 (patch), pinned in the site's npm overrides. Fixes four high-severity
  denial-of-service issues in the WebSocket library of the Docusaurus development tooling.

## [8.5.0] - 2026-12-30

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 44.2.0 → 44.5.0 (minor)
- **serialize-javascript**: 7.1.5 → 7.1.6 (patch)

## [8.4.0] - 2026-12-23

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 44.1.0 → 44.2.0 (minor)
- **es-toolkit**: 1.53.1 → 1.54.0 (minor)
- **dompurify**: 3.5.1 → 3.5.2 (patch)

## [8.3.1] - 2026-12-23

### Fixed
- Reaction viewer: a collapsed reaction group now shows a marker for the triggers of its reactions that are not in the
  view. Clicking it shows them without expanding the group.
- Reaction viewer: on a documentation page, messages, REST APIs and components reached by exploring link to their
  documentation instead of showing "Documentation unavailable".

## [8.3.0] - 2026-12-23

### Added
- `GET /ui-api/service`: the version of the doc service that is running, open and read-only, kept by the browser
  for five minutes.
- An uploaded page may hide its table of contents with `hide_table_of_contents: true` in its front matter.

### Changed
- A release no longer regenerates every part of every site. A part's digest takes a fingerprint of what the site
  generator turns the content into - the site template with its lockfile, the dependencies as installed, the major
  version of Node, minification and a rendering epoch - instead of the version of the doc service. A release that
  leaves those alone regenerates only the parts whose content changed. Upgrading to this version still regenerates
  every part once.
- The footer of every page reads the running version of the doc service live, and the About page no longer names
  it, so that a release changes no page.
- The contents of a page slide in from the right on demand, from a tab labelled *On this page*, instead of taking
  a column beside the article. The article always has the whole width for its tables, diagrams and code; its text
  keeps a reading width of about 80 characters.

### Fixed
- A wide table no longer runs over the table of contents beside it. Every table scrolls in its own box where it
  is wider than the article, and code in a table cell, such as a URL, breaks to fit its column.

### Security
- Update the transitive npm packages css-what to 8.1.0, es-toolkit to 1.53.1 and semver to 6.3.2 and 7.8.6.
- Ignore the domutils findings in `.trivyignore` until 2027-02-23: its only fixed release breaks cheerio, and none
  of its users in the site template parses uploaded content. Remove the expired entry for braces, whose finding
  Trivy no longer reports.

## [8.2.0] - 2026-12-22

### Added
- `GET /ui-api/deployment-log/stages?environment=...`: the recent deployments of all systems on one environment,
  open and read-only, answered only where a site shows the deployment log.

### Changed
- The stage pages of the deployment site read their lists of deployments live from that endpoint, no longer
  written into the pages. A deployment no longer changes the shell of the site, so the shell is no longer
  generated for every deployment.

## [8.1.0] - 2026-12-22

### Changed
- *Last seen* and the *Not seen recently* warning of a component are read live from the new
  `GET /ui-api/architecture/component-sightings`, no longer written into the pages. When a component was last
  seen no longer changes any page, so it no longer rebuilds every part of the site.
- The scheduled architecture import runs each step once per round across all instances, not once per instance.
  It asks once for all environments, and only for the shell and the parts of the systems that changed and
  their neighbors. Every part of each environment is still asked for once a day, and in the first round after
  a start, so a new release reaches every page. The changed systems are logged at INFO.
- A site's search index is built at most every 30 minutes (`jeap.doc.search.min-interval`). An index that
  comes too soon is deferred, not dropped: any instance builds it once the interval is over, also after a
  restart.
- The time windows of the deployment site start at midnight, so its parts no longer change by the hour while
  their data stands still.

### Fixed
- `main.js` no longer differs on every build. The site config named its files by absolute paths into the build's
  workspace, and Docusaurus bundles the config, so every build published a new bundle of half a megabyte.

## [8.0.0] - 2026-12-22

### Dependencies
- **com.microsoft.playwright:playwright**: 1.66.0 → 1.66.1 (patch)
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 43.4.0 → 44.1.0 (major)
- **js-yaml**: 5.6.0 → 5.6.1 (patch)
- **image-size**: 2.1.0 → 2.4.0 (minor)

## [7.6.1] - 2026-12-21

### Security
- Update the transitive npm package image-size to 2.1.0 to fix SNYK-JS-IMAGESIZE-24636134 and SNYK-JS-IMAGESIZE-24636136.
- Ignore the findings SNYK-JS-FLAT-22148819 (flat) and SNYK-JS-URIJS-19963963 (uri-js) in the `.snyk` file: there is
  no fixed release of either package, and the site generation does not reach the vulnerable code.

## [7.6.0] - 2026-12-20

### Dependencies
- **com.microsoft.playwright:playwright**: 1.65.2 → 1.66.0 (minor)

## [7.5.1] - 2026-12-18

### Fixed
- A version in the deployment excerpt of an architecture page breaks within its cell, so a version with a commit
  hash, such as `2.0.0-9e6d1afc…`, no longer pushes the excerpt's table out of its box.

## [7.5.0] - 2026-12-18

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 43.3.0 → 43.4.0 (minor)

## [7.4.1] - 2026-12-18

### Changed
- The reaction viewer keeps a dismissed address warning dismissed: automatic address updates that fail with the
  same reason - on every pan, while the cause lasts, for example in a browser without `CompressionStream` - no
  longer bring it back. It shows again once an address was published in between, and **Share link** shows it.
- Browser tests of the reaction viewer no longer hand a Cytoscape object back from the page. Playwright
  serialized it whole, which took seconds and grew a browser tab to about 4 GB, so the tab could crash under
  load. No change to the service.

## [7.4.0] - 2026-12-18

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 43.0.0 → 43.3.0 (minor)

## [7.3.0] - 2026-12-18

### Changed
- Inside a system's part of the deployment site, the sidebar shows the system's pages under Systems, before
  Stages and Changes, rather than after all the fixed links; a Jira project's pages stay under Changes. The site
  template places a part's pages under the way-out link whose path is above the part's subtree.
- A system's page in the architecture documentation has no table of contents: its few headings are in view, and
  the table of contents took width from its tables and excerpts.
- The details page of a deployment marks the deployment's system in the sidebar, under the opened Systems
  category, once the deployment has loaded; for a system without a page, it marks the stage instead. Before, the
  sidebar stayed closed: the page is no entry of it.

## [7.2.0] - 2026-12-17

### Changed
- The pages of the deployment site have no table of contents and take the whole width beside the sidebar, so
  that their tables wrap as little as the window allows. The site template loads its wide stylesheet for a site
  whose content asks for it (`wideContent` in `site.json`); every other site keeps the theme's reading width.
- `jeap.doc.deploymentlog.presentation.system-overview.include-undeployed` defaults to `false`: a system's current
  state lists only the components running somewhere, as the Confluence pages do. The systems index also lists
  components that only ever had configuration or infrastructure deployments, such as infrastructure-as-code
  workspaces, which got empty rows. Set it to `true` to keep them.

## [7.1.0] - 2026-12-17

### Changed
- The deployment site lists a Jira project only while one of its issues was deployed within
  `changes.activity-period` (30 days by default), as the Confluence pages of the Deployment Log Service do. The
  Jira projects index lists every project a changelog has ever named, misspelt keys of old commit messages too;
  those without a recent deployment no longer get an empty page and an entry in the navigation. A project that
  turns inactive leaves the site, and comes back with its next deployment.

## [7.0.0] - 2026-12-16

### Added
- The deployment site is built in parts: a shell with the start page, the systems index, the stages, the changes
  index and the details page, a part per system at `/systems/<slug>/` and a part per Jira project at
  `/changes/<slug>/`. A webhook call rebuilds only the shell and the parts of the systems and Jira projects it
  named. The hourly and the full import ask for every part, and the content digest skips the parts that did not
  change. A part whose system or Jira project has left the site builds a placeholder page until it is removed.
- A build request that a webhook call led to is taken before requests without one, so a deployment does not wait
  behind a full publication. It counts as asked for two hours before the call, so the lead ends and nothing is
  held up for ever. A shell does not go before a part of its site that was never published.
- Migration `V1_17_0` stores the link lookup of the deployment details and excerpts per part, from the published
  build of each part (`deploymentlog_link_lookup`, `deploymentlog_link_page`). The existing lookups become the
  shell's. A part that leaves the site, or is removed, takes its rows with it.
- `jeap.doc.build.minify` (default `true`): `false` builds sites without JavaScript and CSS minification. Meant for
  test builds; an instance has no reason to turn it off.

### Changed
- The navigation of the deployment site: the shell's Systems and Changes categories link to every part. Inside a
  system's or a Jira project's part, the sidebar shows that part's own pages and fixed links to the start page,
  the systems, the stages and the changes. Another system is reached through the systems index.
- The deployment site is built without the diagram plugins - PlantUML, Mermaid and the reaction views - which no
  page of it uses. This lowers the fixed cost of every build. The version flow, the details and the cell tones
  stay.
- The site plan of the deployment site is computed once and reused by the parts built after it, until a
  deployment-log import ends, and for ten minutes at most. Only the parts that link into the architecture
  documentation read the architecture models.
- The links of the deployment details and excerpts lead to the newest publication of each part.
- `jeap.doc.deploymentlog.webhook.publication` records one sample per part a webhook call led to.
- A deployment site no longer needs a `build.slots` weight above `1`: its parts are small. An instance that set
  one for the builds of the whole site can set it back to `1`, and size its task by the largest part of any site
  (see `docs/configuration.md`).
- The first publication after the upgrade builds every part of the deployment site. The earlier whole-site
  publication is served until the parts and the new shell are published. A webhook call also asks for every
  part that has never been published, so the first call after the upgrade does not publish the new shell before
  them.
- During a rolling update, an instance of an earlier version that still runs after the migration fails to store
  the deployment link lookup. That only costs links in the details and excerpts until the instance is replaced.
- The `[PERF]` lines of `jeap.doc.build.perf-log` no longer force a garbage collection before each heap reading. A
  build is seconds faster; the heap readings show what the heap held at that moment, not what a phase retains.
- The component scan of the web module skips classes excluded by `TypeExcludeFilter`, as `@SpringBootApplication`
  does, so a test's own configuration classes no longer end up in its context.

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 42.7.0 → 43.0.0 (major)

## [6.9.1] - 2026-12-14

### Changed
- No functional changes. Releases the content of 6.9.0 again, because its publication did not complete.

## [6.9.0] - 2026-12-14

### Added
- `PactProviderTestBase` (jeap-doc-test) verifies the Deployment Log Service's contract with the deployment-log
  webhook too, with the provider state `The deployment-log webhook accepts notifications`. The token it signs
  carries the role of the webhook the interaction calls: `deployment-log-notifications` or
  `governance-notifications`, and none for any other path.

## [6.8.0] - 2026-12-14

### Added
- A live deployment excerpt on the generated system and component pages, beside the governance excerpt: per
  component the current version on each environment of the site, versions that differ from production marked,
  and the latest deployments in every state, each linking into the deployment site. The pages read it in the
  browser, so a deployment rebuilds no page; nothing is shown without a deployment site.
- `GET /ui-api/excerpts/deployments?component=` answers the excerpt of up to 100 components from the imported
  deployment log, with a weak entity tag and `no-cache`, `204` where there is nothing to show and `400` without
  a component or with too many.
- `jeap.doc.deploymentlog.excerpts.site` names the deployment site the excerpts link into. It is only needed,
  and then required, where an instance configures more than one site with `content: deployment-log`.
- An index of the deployments by system and component (migration `V1_16_0`).

## [6.7.0] - 2026-12-13

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 42.6.0 → 42.7.0 (minor)
- **qs**: 6.17.1 → 6.17.2 (patch)
- **js-yaml**: 5.5.1 → 5.6.0 (minor)
- **cytoscape**: 3.35.0 → 3.35.1 (patch)

## [6.6.0] - 2026-12-10

### Added
- Import the Deployment Log Service's `/docs-api` into the service's own tables: the new module
  `jeap-doc-deploymentlog` reads the environments, the systems and Jira projects indexes with what they list,
  and every deployment day. An hourly run reads the last `jeap.doc.deploymentlog.import.days-back` days, a nightly
  run reads every day. Hourly runs also read every day until a full run has ended with nothing failed. The days index is
  read unconditionally. Within the run's window, a day missing from the index is removed only after it answers `404`.
- `POST /api/deployment-log/webhook` with the role `deployment-log-notifications` / `write`: answers `202` and
  reads only what the call names. Repeated event IDs are ignored for a day, and calls arriving during an import
  are merged into one.
- `GET /api/deployment-log/imports` reports the three runs; `POST /api/deployment-log/imports` asks for a full
  import.
- `GET /ui-api/deployment-log/deployments?externalId=` returns the fields the deployment pages in
  Confluence showed, from a fixed list, and the deployment site's links. It supports weak entity tags and
  `304`, and returns `404` until a site shows the deployment log.
- The meters `jeap.doc.deploymentlog.import`, `.import.items`, `.import.last.success.age` and
  `jeap.doc.deploymentlog.deployments`.
- The deployment site: a site with `content: deployment-log` is generated from what the import stored. It has
  the systems with their current state, deployment history and component version flows, the recent deployments
  per stage, the deployed Jira issues by project, and one details page that reads a deployment live. The system
  overview and the component page link into the architecture documentation where a component is found in the
  architecture model. The lists are bounded by `jeap.doc.deploymentlog.presentation.*`, checked at startup.
- The details of a deployment carry `links` to the system, component and Jira issue pages of the deployment
  site, as paths relative to the site's root. They lead to the pages of the newest publication, which the build
  stores once the site is published (table `deploymentlog_link_lookup`). The entity tag covers them.
- The timer `jeap.doc.deploymentlog.webhook.publication` measures the time from a webhook call to the publication
  of the deployment site.
- The deployment site colors a cell of the current state by how it compares with the next stage, with a legend
  below the table. A component page draws its versions as a diagram: one line per version through the stages,
  one point per deployment, each linking to its details.
- Table cell tones: a cell that starts with `:cell-tone[meaning]{tone=positive|caution|info}` gets a background
  color in every color scheme, generated and uploaded pages alike. The meaning is read out by screen readers.

### Fixed
- The note under a generated page names what it was written from: the deployment pages say the Deployment Log
  Service and the governance pages the Governance Service, not the architecture model.

## [6.5.0] - 2026-12-09

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 42.5.0 → 42.6.0 (minor)
- **js-yaml**: 5.5.0 → 5.5.1 (patch)

## [6.4.0] - 2026-12-09

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 42.2.0 → 42.5.0 (minor)
- **serialize-javascript**: 7.1.4 → 7.1.5 (patch)
- **@matfsw/docusaurus-plantuml-plugin**: 1.8.18 → 1.8.19 (patch)

## [6.3.0] - 2026-12-08

### Added
- Show the last observed date from Reaction Observer V2 in reaction tooltips when available.
- Restyle superseded-reaction controls and retain each Show/Hide toggle after revealing a reaction.

## [6.2.0] - 2026-12-07

### Added
- Show Kafka topics in reaction graph details, tables and search. Missing or blank topics are shown as unknown.
  Diagram labels show message names without topics and retain the existing `Event`/`Command` suffix shortening.
- Preserve message topics from Observer V2 snapshots and distinguish them in shared reaction links.

### Changed
- Shared reaction links created before a message's topic was known no longer resolve once the observer
  delivers the topic.

### Fixed
- Exclude synthetic topic labels from Explorer path search and live reaction-table filters; known topics remain searchable.

## [6.1.1] - 2026-12-07

### Changed
- Update transitive postcss-selector-parser to 6.1.6 and 7.2.1 to fix SNYK-JS-POSTCSSSELECTORPARSER-23775765.
- Ignore the two domutils findings SNYK-JS-DOMUTILS-23745867 and SNYK-JS-DOMUTILS-23745872 in a `.snyk` file:
  domutils is not used when a site is generated, and the fixed version cannot be used with Docusaurus yet.

## [6.1.0] - 2026-12-06

### Dependencies
- **com.microsoft.playwright:playwright**: 1.65.1 → 1.65.2 (patch)
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 42.0.0 → 42.2.0 (minor)
- **websocket-driver**: 0.8.2 → 0.8.3 (patch)
- **dompurify**: 3.5.0 → 3.5.1 (patch)

## [6.0.1] - 2026-12-04

### Changed
- The sidebar of the documentation site can be resized: drag its right edge, or focus the handle and use the
  arrow keys, Home and End. A double-click or Enter returns to the default width. The width is remembered in the
  browser.

## [6.0.0] - 2026-12-03

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.46.0 → 42.0.0 (major)
- **source-map-js**: 1.2.4 → 1.3.0 (minor)

## [5.1.1] - 2026-12-03

### Changed
- Update transitive parse5 to 8.1.1 to fix SNYK-JS-PARSE5-22742152.
- Resolve site dependencies exclusively from the public npm registry.

## [5.1.0] - 2026-12-02

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.45.1 → 41.46.0 (minor)

## [5.0.0] - 2026-12-02

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.44.0 → 41.45.1 (minor)
- **websocket-driver**: 0.8.1 → 0.8.2 (patch)
- **terser**: 5.51.3 → 5.51.4 (patch)
- **http-proxy-middleware**: 2.0.12 → 4.2.2 (major)

## [4.23.0] - 2026-12-02

### Dependencies
- **http-proxy-middleware**: 2.0.10 → 2.0.12, fixes CVE-2026-140102 and CVE-2026-140103
- **terser**: 5.50.0 → 5.51.3, fixes CVE-2026-140012
- **websocket-driver**: 0.7.5 → 0.8.1, fixes CVE-2026-140001 to CVE-2026-140005
- **ws**: 7.5.13 → 7.5.14 and 8.21.3 → 8.23.0, fixes CVE-2026-140009

## [4.22.0] - 2026-12-01

### Dependencies
- **cross-spawn**: 7.0.6 → 7.1.2 (minor), fixes CVE-2026-137199

## [4.21.0] - 2026-11-27

### Added

- Download the displayed reaction graph as a standalone PNG, including offscreen contents, existing layout,
  pins and a legend in the light palette. Export resolution adapts to image limits.

### Changed

- Import complete reaction graphs from the Observer V2 API, including HTTP operations, generic interfaces
  and reaction metadata. Existing V1 snapshots remain readable until replaced; their ETags are not reused.
- REST nodes omit the provider name when a directly connected visible reaction group supplies it and
  no other visible provider exposes the same method and path.
- Reaction viewer controls stay right-aligned when the toolbar wraps.

## [4.20.0] - 2026-11-26

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.42.0 → 41.44.0 (minor)

## [4.19.0] - 2026-11-25

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.41.0 → 41.42.0 (minor)
- **dompurify**: 3.4.18 → 3.5.0 (minor)

## [4.18.1] - 2026-11-23

### Fixed
- Sharing reaction views containing separate triggerless groups of the same component now identifies those
  groups within the exact published snapshot instead of rejecting the link as ambiguous.

## [4.18.0] - 2026-11-22

### Dependencies
- **com.microsoft.playwright:playwright**: 1.65.0 → 1.65.1 (patch)
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.39.0 → 41.41.0 (minor)
- **source-map-js**: 1.2.2 → 1.2.4 (patch)

## [4.17.0] - 2026-11-19

### Added
- **Reaction Graph Explorer** at `/reactions/`, accessible from the header and Documentation footer in the
  current site and environment after the shell has published the Explorer and a reaction snapshot.
  **Find an entry** searches the complete published graph for messages, variants,
  components with a known system and HTTP/generic interfaces without drawing the whole graph. Selecting a
  result opens its entry view and sets a new Reset baseline; Back restores the preceding view and baseline.
  Node menus link to available component, message and REST documentation in the current environment,
  with separate choices when several structure templates document the same target.
- **Find paths** in the Explorer, with searchable endpoints, keyboard navigation and removable selection
  chips. Only connected, unselected interfaces are offered. Search drafts and selections survive tab changes;
  **Show paths** displays their connections. Path selection is available only in the Explorer.
- **Search this graph** in each viewer's toolbar. It searches displayed contents, including offscreen nodes
  and collapsed components, while excluding hidden contents. Selecting a result centres and briefly highlights
  it in yellow without changing expanded contents, node positions, pins, history or the Reset baseline.

### Changed
- `reactions` is reserved as an environment ID on every site, even without a configured observer, to keep
  Explorer URLs stable. Existing environments with this name must be renamed before upgrading.
- Reaction groups start collapsed, including in path views. A separate outgoing opener reveals direct
  actions without expanding the group. Hidden actions reuse this opener instead of adding a second button.
  Previously shared links retain their original presentation.
- Shared reaction links scroll directly to the addressed graph, including viewers below the fold. Link
  generation failures appear as yellow warnings; restoration failures remain red. Both can be dismissed.
- Reactions with identical signatures can be shared using a reference bound to the exact published snapshot.
  Unique semantic reaction references continue to survive snapshot changes.

### Fixed
- Viewer feedback no longer intercepts clicks on graph and source controls; its dismiss button remains usable.

## [4.16.0] - 2026-11-18

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.37.0 → 41.39.0 (minor)
- **dompurify**: 3.4.17 → 3.4.18 (patch)

## [4.15.0] - 2026-11-18

### Added
- Show a live governance excerpt on the generated system and component pages: the system's score, trend and
  last 14 days, and per component its score and the rules it fails, each linking into the governance site. The
  pages read it in the browser, so a scoring run rebuilds no page; nothing is shown without governance data.
- `GET /ui-api/excerpts/governance/systems?system={system}` answers the excerpt from the stored governance data,
  with a weak entity tag and `no-cache`, and `204` where there is nothing to show.
- `jeap.doc.governance.excerpts.site` names the governance site the excerpts link into. It is only needed, and
  then required, where an instance configures more than one site with `content: governance`.
- A system's root page lists its components, each linking to its page on the site.
  `StructureTemplate.componentPage` says where a template writes a component's page.
- `/ui-api` is the API the pages read in the browser: open and read-only (`GET` and `HEAD`), with a security
  filter chain of its own. `/api/**` keeps requiring a bearer token. `ui-api` is reserved as an environment id
  of the default site.

### Changed
- The live status of a site moves from `<base URL of the site>live-status.json` to
  `GET /ui-api/sites/{site}/live-status`. The old address is no longer answered: an About page generated before
  links the old one until its site is generated again, and shows the schedule cells as written until then.
- Write the `jeap-excerpts` placeholder on the generated system and component pages, which changes the content
  of every system part once.

## [4.14.0] - 2026-11-15

### Dependencies
- **com.microsoft.playwright:playwright**: 1.64.0 → 1.65.0 (minor)
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.36.0 → 41.37.0 (minor)
- **cytoscape-dagre**: 4.0.1 → 4.1.0 (minor)
- **cytoscape**: 3.34.4 → 3.35.0 (minor)
- **@matfsw/docusaurus-plantuml-plugin**: 1.8.17 → 1.8.18 (patch)

## [4.13.0] - 2026-11-12

### Added
- An uploaded Markdown page may order itself among the other items of its chapter with `sidebar_position`,
  or place itself directly before or after one named item - a generated sibling included - with
  `sidebar_after` or `sidebar_before`. Checked at upload: `sidebar_position` has to be a finite number, and
  at most one reference key may be given, as a single non-blank name; neither reference key is accepted on a
  static site's page.
- For a system's, a component's or a library's documentation, an uploaded page's `sidebar_after` or
  `sidebar_before` is checked against what the chapter will hold once the upload is taken over: this upload's
  own pages, the template's generated siblings, and the chapter's currently stored microsites
  (`UNKNOWN_REFERENCE`). Those references must not introduce a cycle (`CYCLIC_ORDER`). The set the upload
  replaces does not count, so a page that moves only has to say where it goes now.
- An HTML microsite upload may name the same placement with the `sidebar-position`, `sidebar-after` and
  `sidebar-before` parameters - it has no front matter of its own to carry them in. Refused for any other
  `source-format`.
- Every chapter landing page lists the chapter's contents - generated, uploaded and microsite pages alike -
  in the sidebar's own order. The list is rendered from the sidebar by the site template, never written into
  the page, so it can never link to a page the build left out.
- A folder directly below a chapter that holds at least one page is now a group - one level, reusing the
  chapter's own rules one level down. Its label and its place among the chapter's own items come from its own
  landing page (`index.md`, `readme.md`, or a page named like the folder); without one, the group is labelled
  by its folder and a fallback landing page is generated instead. Either way the landing page lists the
  group's contents below it, the same way a chapter's own does. A reference inside a group resolves only
  against that group's own pages. New findings `UNKNOWN_REFERENCE` and `CYCLIC_ORDER` apply at a group's own
  level too, and `COLLIDING_NAME` now also covers a group's stripped name against a document of its chapter,
  and two pages of one group at one route.

### Changed
- Migration `V1_13_0` adds nullable `order_position`, `order_direction` and `order_reference` to
  `custom_page` and `custom_set`, and nullable `sidebar_position`, `sidebar_after` and `sidebar_before` to
  `documentation_upload`.
- arc42's chapter landing pages no longer write a fixed bullet list repeating their generated siblings' links,
  or the sentence saying a chapter's pages are in the navigation - the rendered chapter-contents list replaces
  both.

## [4.12.0] - 2026-11-12

### Added
- Undo the newest 100 semantic actions independently in each reaction viewer, including combined actions,
  focus and reset. Share versioned view links that replay atomically on the current site and environment
  graph, use stable semantic targets and report missing or ambiguous targets and links over 16,384 characters.
- Restore zoom, pan and node positions from before the action with viewer Back. Shared links retain zoom
  and the centred graph point across different canvas sizes.
- Shorten shared links with a deduplicated reference table, compact step tuples and native DEFLATE raw
  compression before Base64URL encoding. Accept one versioned format and bound decoded data to 256 KiB
  and replay to 2,048 steps, independently of the 100-step undo buffer.
- Show a brief copy confirmation beside the reaction viewer's toolbar. Sharing updates the browser address
  without reloading, adding a navigation entry or resetting either viewer's state and undo history.
- Update the address automatically after semantic actions, zoom and pan, with a 250 ms debounce. The last
  interacted viewer owns the link; stale encoders cannot overwrite it. Cache semantic targets per graph and the compact payload per
  session and remove a stale link if the current view cannot be encoded.
- Group reaction-viewer controls from left to right by history, sharing/source and view, with wider separator
  spacing and view controls ordered as zoom, Fit all, minimap and full screen. Use the same brief copy confirmation
  for links and JSON source. Export readable JSON with local element IDs and structured hidden references
  instead of nested JSON-encoded internal IDs.

## [4.11.0] - 2026-11-12

### Added
- `jeap.doc.generator.schema-table-groups` groups tables with the same structure under different names into
  one entry per component, such as one table per entity and month. Only matching tables of the same columns
  and primary key are grouped, and the entry lists its entities with their range and the foreign keys that
  all of its tables declare.
- `jeap.doc.generator.max-schema-group-members` bounds the entities such an entry lists (default 1000).

### Changed
- Group tables of one name pattern and shape on a database schema page from two tables on, instead of five,
  so a table partitioned by month no longer lists its first months one by one.
- The Key column of a database schema page names the entry a foreign key points at - the family of
  partitions or the configured group - rather than one of its tables, as the arrow on the diagram does.
- A family of partitions shows the foreign keys all of its tables declare, and says how many keys only some
  of them declare, instead of showing the keys of its first table as the family's.

## [4.10.0] - 2026-11-11

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.34.0 → 41.36.0 (minor)

## [4.9.0] - 2026-11-11

### Added
- Hide connected subgraphs in both directions as a separate action from Hide and Hide outgoing paths;
  pins stop traversal and unrelated regions remain visible.
- Focus reaction-chain interfaces, reactions and component groups. Expand incoming or outgoing connections
  by a chosen edge depth, or click numbered boundary circles to reveal direct neighbours across systems.
- Pin elements, hide nodes or groups, and hide outgoing paths. Restore hidden neighbours through diagram
  markers, preserve pins when collapsing groups and explicitly reveal superseded reactions. Keep each
  viewer's selection independent and recalculate flow widths from its visible contributions.

### Changed
- Briefly highlight the surviving predecessor or successor after hiding, using the same yellow style as
  newly shown content, and keep that node in view without pinning it.
- Automatically fit the starting point and all newly expanded nodes and connections with minimal panning.
  Highlight new elements briefly.
- Start component groups collapsed and pin the selected message variant in message views. Reserve path
  selection for the standalone explorer.
- Organize context-menu actions into categories with separators and icons. Show only the applicable
  expand or collapse action for a group.
- Mark pinned elements with a red pin badge that remains fully visible outside node borders. Show foreign
  system borders on component groups and interfaces, without repeating them on individual reactions.

### Fixed
- Keep connected sibling reactions when hiding one reaction. Remove only orphan direct neighbours;
  the separate Hide outgoing paths action follows outgoing connections and stops at pins.
- Keep hidden trigger and action connections out of the live reaction table until their interfaces are shown again.
- Wait for rendered page content in the table navigation browser test before navigating back.
- Keep explicit hiding and superseded reactions unchanged when expanding a group through its menu; retain
  the numbered group marker as a separate restore action. Preserve the native context menu in the source view.
- Suppress the native browser context menu throughout the reaction diagram and its menu, in normal and
  fullscreen views, while preserving browser context menus elsewhere on the page.
- Keep graph-action targets visible through relayout and retain their screen position, zoom and keyboard
  target where possible, independently of semantic focus.
- Include cycle-closing connections in the maximum expansion depth, even when their endpoints are already
  visible, while retaining the 50-edge expansion limit.

## [4.8.2] - 2026-11-11

### Changed
- **Governance site layout**: `systems/` is now the landing page with the system scores table, and the root page
  is a short introduction. A system page shows Overall, Component score and the score history chart; the daily
  score table is gone. Component pages moved to `systems/<system>/<component>/`, without a `components` folder.
- A rule's explanation is a collapsed fold on an active rule's page, and the per-system conformance table is
  sorted by rate, best first.
- The further lines of a rule's result are shown as a bullet list. The component page left them out, and the
  grace period table joined them with semicolons.

## [4.8.1] - 2026-11-10

### Fixed
- `PactProviderTestBase` (jeap-doc-test) addresses the token it signs to the application under verification: its
  audience is the resource id the jEAP security starter validates (`jeap.security.oauth2.resourceserver.resource-id`,
  by default `spring.application.name`). The verification now passes with `strict-audience-validation: "on"`,
  so an instance no longer has to lower the mode for its Pact provider test.

## [4.8.0] - 2026-11-09

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.29.1 → 41.34.0 (minor)
- **org.jsoup:jsoup**: 1.23.2 → 1.24.1 (minor)
- **@matfsw/docusaurus-plantuml-plugin**: 1.8.15 → 1.8.17 (patch)

## [4.7.0] - 2026-11-09

### Added
- **Governance site**: a site with `content: governance` publishes the Governance Service's scoring data: a system
  scores overview, a page per system and component with score, trend and score history chart, a page per rule
  with its explanation and conformance, and a rules overview with exemptions. See
  [The governance site](docs/governance-site.md).
- **Governance import**: the new adapter `jeap-doc-governance` reads the Governance Service's `/docs-api` indexes
  conditionally and fetches only new or changed resources. It runs on `jeap.doc.governance.import.cron`
  (default `0 55 6-20 * * MON-FRI`), one instance at a time, reports metrics under `jeap.doc.governance.*` and
  keeps serving the last published site if a run fails.
- **Governance webhook**: `POST /api/governance/webhook` (role `governance-notifications` / `write`) lets the
  Governance Service report a completed scoring run. It answers `202`, ignores repeated event IDs and merges
  concurrent calls into one further import.
- **`jeap-doc-test`**: base class for verifying the Pact contracts other services hold with the doc service as
  provider. See [the architecture](docs/architecture.md#verifying-the-contracts-the-service-is-a-provider-of).

### Changed
- Database migration `V1_12_0` creates the tables `governance_import` and `governance_resource`; every instance
  runs it, whether or not it configures a Governance Service.

### Fixed
- `SystemParameterInterceptor.preHandle` returned the same value from two `return` statements (Sonar).

### Dependencies
- **open** 8.4.2 and 10.2.0 → 11.0.4 (CVE-2026-119025), pinned in the site template's `overrides`. An instance has
  to rebuild its site image, because the lockfile changed.

## [4.6.0] - 2026-11-06

### Changed
- **Message schema import**: where the architecture repository lists the tag of every message type version in
  its message type index, a version whose listed tag is the stored one is confirmed without a request, and only
  new and changed versions are fetched. An architecture repository that lists no tag per version is asked about
  every version as before, so the two can be rolled out in either order. The first import after the architecture
  repository starts listing tags fetches every version once.

## [4.5.0] - 2026-11-05

### Added
- Add an interactive reaction viewer for systems, components and message variants, with zoom, full screen,
  minimap, JSON source and independently collapsible groups. Show the current focus and reaction count,
  daily medians, hidden reactions and foreign systems. Tables follow visible reactions, retain search and
  sorting, and fall back to generated content if the viewer is unavailable, including on sites without
  environments. Defer diagram rendering until the viewer approaches the viewport.
- Link viewer context menus to component, event, command and REST documentation.
- Import and validate one complete reaction snapshot per environment and publish it through the site shell.
  Use V1 with V2-ready storage and readers; retain the last valid snapshot on failure and isolate API-version tags.

### Changed
- Include readable node identities and group ownership and grouping metadata in the graph JSON source.
- Derive reaction pages, variants, tables and links from the same snapshot. Preserve opaque identities,
  system-qualified ownership, HTTP and unknown interfaces, superseded reactions and predecessor history.
  Keep domain records separate from the browser graph format.
- Replace the subject-specific reaction imports of 4.4.0 with full snapshots in 4.5.0. Migration `V1_11_0` removes subject snapshots and renames `upstream_name` to `source_format`; the next import fetches the first full snapshot.

## [4.4.0] - 2026-11-03

### Added
- **Static sites**: a site with `content: static-site` publishes a Markdown tree uploaded for the site itself (`type=site-docs`, role `<system-name>_%<site>_@site-uploads_#write`) as it is. `DELETE /api/docs/custom/sites` removes the tree.
- **Sites without environments**: `per-environment: false` publishes one tree at the site root, without environment switcher or banner.
- **Site tabs and instance title**: with several sites, or with `jeap.doc.publication.title`, the header bar names the instance and links the sites as tabs, labelled by `navigation-label`.
- **Build-slot weight**: `jeap.doc.sites.<id>.build.slots` lets a memory-heavy site take several of the `max-concurrent-parts` build slots.

### Changed
- Database migration `V1_10_0`: the documentation set and subject of a static site name no system and no template.

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.29.0 → 41.29.1 (patch)
- Site dependencies: **pagefind** 1.5.2 → 1.6.0, **@matfsw/docusaurus-plantuml-plugin** 1.8.14 → 1.8.15 and
  **qs** 6.17.0 → 6.17.1. An instance has to rebuild its site image, because the lockfile changed.

## [4.3.0] - 2026-11-02

### Dependencies
- Update site dependencies: **fast-uri** 3.1.8 → 3.1.9 and **joi** 17.13.8 → 17.13.9. An instance has to
  rebuild its site image, because the lockfile changed.

## [4.2.1] - 2026-10-29

### Dependencies
- Update site dependencies to fix security vulnerabilities: **follow-redirects** 1.16.1 → 1.16.2 (CVE-2026-116689, SNYK-JS-FOLLOWREDIRECTS-21762031) and **webpack-dev-server** 5.2.6 → 5.2.7 (CVE-2026-112085, SNYK-JS-WEBPACKDEVSERVER-21431002). An instance has to rebuild its site image, because the lockfile changed.

## [4.2.0] - 2026-10-29

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.27.0 → 41.29.0 (minor)

## [4.1.0] - 2026-10-27

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.25.0 → 41.27.0 (minor)

## [4.0.0] - 2026-10-27

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.23.0 → 41.25.0 (minor)
- **unist-util-visit**: 5.1.0 → 5.2.0 (minor)
- **serialize-javascript**: 7.1.2 → 7.1.4 (patch)
- **qs**: 6.16.1 → 6.17.0 (minor)
- **body-parser**: 1.20.9 → 2.4.0 (major)
- **@matfsw/docusaurus-plantuml-plugin**: 1.8.8 → 1.8.14 (patch)

## [3.17.1] - 2026-10-26

### Dependencies
- Update site dependencies to fix a security vulnerability: **body-parser** 1.20.6 → 1.20.9 (CVE-2026-111181). An
  instance has to rebuild its site image, because the lockfile changed.

## [3.17.0] - 2026-10-21

### Dependencies
- **com.microsoft.playwright:playwright**: 1.63.0 → 1.64.0 (minor)
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.21.0 → 41.23.0 (minor)
- **@matfsw/docusaurus-plantuml-plugin**: 1.8.6 → 1.8.8 (patch)

## [3.16.1] - 2026-10-21

### Dependencies
- Update site dependencies to fix security vulnerabilities: **follow-redirects** 1.16.0 → 1.16.1 (CVE-2026-111755,
  CVE-2026-111756), **launch-editor** 2.14.1 → 2.14.2 (CVE-2026-112942, CVE-2026-112943, CVE-2026-112944),
  **katex** 0.16.47 → 0.18.10 (CVE-2026-103923) by way of **mermaid** 12.1.0 → 12.2.0, and
  **postcss-selector-parser** 6.1.4 → 6.1.5 (CVE-2026-104844, fixed in 6.1.5 by a backport). An instance has to
  rebuild its site image, because the lockfile changed.

## [3.16.0] - 2026-10-19

### Added
- Uploaded documentation follows the deployment of what it documents. Every system and component documentation
  was uploaded for is `AWAITING_DEPLOYMENT` until the architecture import finds it in the model, `DEPLOYED`
  while it is there, and `UNDEPLOYED` once it has left - which is when all of its documentation is removed. A
  system with no component left in the model is undeployed with its components, unless one of them is still
  awaiting deployment. Library documentation is never
  removed this way: a library is deployed nowhere. Nothing awaiting deployment or deployed is ever removed, and an upload for an undeployed
  subject makes it await deployment again. Decided after every successful model import, with no schedule or
  configuration of its own, see
  [When a subject is undeployed](docs/custom-documentation.md#when-a-subject-is-undeployed).
- A migration adds the table `custom_subject_deployment`. Documentation uploaded before starts out awaiting
  deployment, so upgrading removes nothing.

## [3.15.0] - 2026-10-18

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.20.0 → 41.21.0 (minor)
- **qs**: 6.16.0 → 6.16.1 (patch)
- **js-yaml**: 5.4.3 → 5.5.0 (minor)

## [3.14.0] - 2026-10-14

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.19.0 → 41.20.0 (minor)
- **react-dom**: 19.3.0 → 19.3.1 (patch)
- **react**: 19.3.0 → 19.3.1 (patch)
- **dompurify**: 3.4.16 → 3.4.17 (patch)

## [3.13.0] - 2026-10-12

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.17.1 → 41.19.0 (minor)
- **uuid**: 14.0.2 → 14.0.3 (patch)

## [3.12.1] - 2026-10-07

### Dependencies
- **js-yaml**: 5.4.2 → 5.4.3 (patch)

## [3.12.0] - 2026-10-07

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.14.0 → 41.17.1 (minor)
- An instance has to rebuild its site image, because the lockfile changed.

## [3.11.1] - 2026-10-06

### Dependencies
- Update site dependencies to fix security vulnerabilities: **compression** 1.8.1 → 1.8.2 (CVE-2026-87776),
  **proxy-addr** 2.0.7 → 2.0.8 (CVE-2026-90711), **source-map-js** 1.2.1 → 1.2.2 (CVE-2026-93749) and
  **tinypool** 1.1.1 → 2.2.0 (CVE-2026-104848, CVE-2026-104849), all pinned through `overrides`. An instance has
  to rebuild its site image, because the lockfile changed.

## [3.11.0] - 2026-10-05

### Dependencies
- Update site dependencies to fix security vulnerabilities: **dompurify** 3.4.14 → 3.4.16 and
  **http-cache-semantics** 4.2.0 → 4.3.0.

## [3.10.1] - 2026-10-02

### Fixed
- Omit the tagging directive when copying Markdown bundles for compatibility with S3 stores that reject
  `REPLACE`. Set the current-documentation tag separately before making the set current. If tagging fails,
  the previous set remains unchanged and the new copy is left unreferenced.

## [3.10.0] - 2026-10-01

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.13.0 → 41.14.0 (minor)

## [3.9.0] - 2026-10-01

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.10.0 → 41.13.0 (minor)

## [3.8.0] - 2026-09-30

### Dependencies
- Update transitive site dependencies to fix security vulnerabilities: **brace-expansion** 1.1.18 → 1.1.21,
  **fast-uri** 3.1.6 → 3.1.8, **image-size** 2.0.2 → 2.0.4, **joi** 17.13.6 → 17.13.8, and
  **webpack-dev-middleware** 7.4.5 → 7.4.6.

## [3.7.0] - 2026-09-27

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.9.0 → 41.10.0 (minor)

## [3.6.0] - 2026-09-23

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.7.0 → 41.9.0 (minor)
- **serialize-javascript**: 7.1.1 → 7.1.2 (patch)

## [3.5.0] - 2026-09-17

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.5.1 → 41.7.0 (minor)

## [3.4.0] - 2026-09-16

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.3.0 → 41.5.1 (minor)

## [3.3.0] - 2026-09-15

- New property `jeap.doc.generator.view-excluded-relations` leaves a single **relation** out of the diagrams and the relations tables - the platform's plumbing, such as every component uploading its schemas to the architecture repository. It removes arrows and never boxes, unlike `view-excluded-components` beside it, and the component it names says so on its own page. Neither reaches the counterpart columns - see [Configuration](docs/configuration.md).
- A whitebox picture is drawn in one of three ways, by how many relations it carries: in full up to `jeap.doc.generator.max-detailed-edges` (20), folded to one grey line per pair of boxes up to `jeap.doc.generator.max-diagram-edges` (40), and not at all above that - the page then says so in a sentence naming how many there were. The components table and the relations table are written in full whatever the picture did - see [Generating the documentation](docs/generation.md#how-much-a-whitebox-picture-draws).
- The whitebox page gains a third possible picture, *Across the system boundary* - the components that exchange something outside, the neighbours as one box each, and only the arrows between them. It is drawn where the whole picture is over the bound, so a large system keeps a picture of what crosses its boundary.
- Every architecture diagram is laid out left to right, and the spacing of all of them goes back to about the engine's defaults (`nodesep` 20, `ranksep` 45).

- A component's pages name who is on the other side: the **Callers** of each REST operation with its Pact contract, and the **Consumers** and **Publishers** of its messages, three per cell and the rest behind a `+N more` chip - see [Generating the documentation](docs/generation.md#who-is-on-the-other-side-on-a-components-pages).
- Every table can be sorted by a click on a header and one of more than 15 rows filtered; a message page lists its versions with the key and the value schema folded into the row - see [Generating the documentation](docs/generation.md#every-table-can-be-sorted-and-a-long-one-filtered).
- A reaction table heads its last column **Median per day**, reads that number off the reaction instead of off its trigger, and names the variant of a message beside its type.
- The generated pages are reworded throughout, every timestamp reads to the second in the default time zone, the sidebar shows the path to the open page, and a chapter the model has nothing for is left out.
- A `:::details[Summary]` directive folds part of a page, the diagrams draw an event, a command and a REST call differently, and the new property `jeap.doc.generator.view-excluded-components` keeps a component out of the views of other pages - see [Configuration](docs/configuration.md).
- The reads behind the published site, its status and the import states go to the read replica where the instance configures one (`jeap.datasource.replica.enabled`).

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 41.1.0 → 41.3.0 (minor)
- **com.microsoft.playwright:playwright**: 1.62.0 → 1.63.0 (minor)
- **@matfsw/docusaurus-plantuml-plugin**: 1.8.5 → 1.8.6 (patch)

## [3.2.0] - 2026-09-15

- An asset of a Markdown set may lie in a folder inside its chapter, up to five folders deep; a page still lies directly in its chapter - see [What an upload is validated against](docs/upload-validation.md).
- The folder right below a chapter may not carry a name the doc service writes into it (`RESERVED_NAME`), and a file may not have the path of a folder of its set (`COLLIDING_NAME`); the site generator skips such a file of a set stored earlier instead of failing the build.
- arc42 takes `pdf`, `txt`, `csv`, `json`, `yaml` and `yml` files beside its Markdown and images.
- A link to such a file works: Docusaurus writes it with a trailing slash, and the service redirects that URL to the file instead of answering `404`.
- New property `jeap.doc.custom.additional-asset-extensions` adds asset types to a Markdown set - see [Configuration](docs/configuration.md).

## [3.1.0] - 2026-09-14

- Uploaded HTML is published as a sandboxed microsite under `/microsites/`, framed in a page of the site - see [The documentation a team writes](docs/custom-documentation.md).
- Every microsite HTML page gets one injected script: an in-memory storage and cookie shim for the sandboxed document.
- Raw HTML in Markdown is escaped, uploaded SVGs are served sandboxed, and the CSP gains `frame-src 'self'` - see [Security](docs/security.md).
- Microsite content is searchable, and results show their kind and can be narrowed with filter chips - see [Search](docs/search.md).
- New microsite, search and HTML properties; `microsites` and `_jeap-search.tsv` are reserved - see [Configuration](docs/configuration.md).
- New module `jeap-doc-html` reads uploaded HTML as text behind `HtmlText`, the only module holding an HTML parser.

## [3.0.0] - 2026-09-13

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 40.11.0 → 41.1.0 (major)
- **js-yaml**: 5.4.1 → 5.4.2 (patch)
- **@matfsw/docusaurus-plantuml-plugin**: 1.8.1 → 1.8.5 (patch)

## [2.2.0] - 2026-09-11

- Uploaded Markdown documentation is published: a set is taken over when it is uploaded and written into the
  chapters of the generated site - see [The documentation a team writes](docs/custom-documentation.md).
- A system, component or library the architecture model does not hold is published all the same, from what was
  uploaded for it, and libraries have a place beside the components of their system.
- An upload is refused with `422` if its set would not be published; `jeap.doc.upload.validation.max-paths` is
  `200`, down from `10000`, because it now bounds an upload rather than only the advisory endpoint.
- `DELETE /api/docs/custom/{sets,subjects,systems}` remove what a team uploaded - see [the API](docs/api.md) -
  and a nightly job sweeps the objects no set references.
- The bucket gains a `current/` prefix tagged `jeap-doc-content=current`, which **no lifecycle rule may
  expire** - see [Operating the bucket](docs/operating-the-bucket.md).

## [2.1.0] - 2026-09-10

- Reactions are imported from the reaction observer service, as steps of the architecture import.
- Runtime views for reactions are generated: Chapter 6 of a system and of a component, and a message's page.
- A message on a reaction graph links to its own page focused on itself, and the diagram of a variant is
  addressed by a slug of that variant.

## [2.0.0] - 2026-09-09

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 40.9.2 → 40.11.0 (minor)
- **react-dom**: 19.2.8 → 19.3.0 (minor)
- **react**: 19.2.8 → 19.3.0 (minor)
- **js-yaml**: 4.3.2 → 5.4.1 (major)

## [1.5.0] - 2026-09-09

- The site has a search again: a box in the navbar and a results page at `/search`, both scoped to the reader's environment. A result names the system and component it is in, marks what matched, and leads to the page's route rather than to its numbered path.
- One index over the whole site, built at the end of the build pass that published it - no schedule, and never able to fail a publication.
- `jeap.doc.build.history-retention` is `P14D`, down from `P90D`. **pagefind** joins the site template, so an instance has to rebuild its site image or set `jeap.doc.search.enabled: false`.
- Getting started documents `jeap-doc-service-instance` as the **parent** of an instance beside the dependency form it already showed: the parent version then names the doc service, the dependency management of the template and the jEAP parent that version was built against, and it says which two settings of this build an instance undoes - the javadoc artifact, and the skip an `unpack-site-manifest` execution inherits.

## [1.4.0] - 2026-09-08

- Component documentation is generated: an arc42 tree per component - context view, database schema, REST API, messages.
- A site is published as one build per system, several at a time, and only where the content digest moved.
- A component context view names the components it exchanges something with, each inside the system that owns it.
- A component's *Messages* page carries the messages of **every** system it has a contract on, not only its own system's, names the defining system in a column of its own and links into that system's tree. A contract is matched on the system and the component, so a same-named component of another system is not mistaken for it.
- An upload's structure can be checked before it is sent: `POST /api/uploads/docs/validation`. A leading number is taken off a document's name before it is compared, because the site generator does the same: `01-rest-api.md` is reported as a reserved name, and two names that differ only in their number as `COLLIDING_NAME`.
- The architecture import asks for the documentation **once, after its whole chain** rather than after the model step. A build is no longer started while the OpenAPI specifications and database schemas of the same environment are still being fetched, and an artifact that is newly replicated while the landscape stands still is published rather than waiting for the model to move.
- After the upgrade to a site published in parts, the previous whole-site publication goes on serving its stylesheets, scripts and images too: a shared path that the site's shared prefix does not hold falls back to the publication of the part that owns it. Without it every page of the site arrived without its layout until the shell had been rebuilt.
- `DELETE /api/sites/{site}/parts/{part}` answers `503` and **keeps the build records** when the objects could not be deleted, when a build holds the part, or when it was published again in between. The records are the only thing that names what a part published, so removing them after a failed deletion left the objects in the bucket with nothing to find them by.

### Removed

- **The About page no longer shows a page count or a size.** Every part writes those numbers, and only the part carrying that page publishes them where the page can fetch them - so both read as the whole site's while being one part's.

### Dependencies
- **@matfsw/docusaurus-plantuml-plugin**: 1.7.1 → 1.8.1 (minor), with **@plantuml/core** 1.2026.7 → 1.2026.8. An instance has to rebuild its site image: the startup check refuses a `node_modules` installed from a different lockfile.
- **js-yaml**: 4.3.1 → 4.3.2 and **qs**: 6.15.3 → 6.16.0, both pinned through `overrides` because both are transitive. They close CVE-2026-84375 (`js-yaml`, denial of service in YAML parsing) and CVE-2026-82417 and CVE-2026-82562 (`qs`, denial of service in `stringify` and through an array-limit bypass). The site image has to be rebuilt for the same reason as above.

## [1.3.0] - 2026-09-06

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 40.8.0 → 40.9.2 (minor)

## [1.2.0] - 2026-09-03

### Added

- **The system documentation is generated** as one arc42 tree per system: components, messages, schemas, diagrams.
- **The architecture repository is imported hourly into the doc service's own database**; a build reads that copy.
- **arc42 is a module of its own**, `jeap-doc-template-arc42`, and every page goes through `jeap-doc-markdown`.
- **An "About This Documentation" page** per environment names what the model contributed and what the build cost.
- **Every site but the default is served below `/site/`**: the URL of every named site changes, with no redirect.

## [1.1.1] - 2026-09-03

### Dependencies
- **@matfsw/docusaurus-plantuml-plugin**: 1.7.0 → 1.7.1 (patch)

## [1.1.0] - 2026-09-02

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 40.5.0 → 40.7.0 (minor)
- **serialize-javascript**: 7.1.0 → 7.1.1 (patch)
- **docusaurus-plugin-llms**: 0.5.1 → 0.6.0 (minor)
- **@matfsw/docusaurus-plantuml-plugin**: 1.6.2 → 1.7.0 (minor)

## [1.0.0] - 2026-08-28

### Dependencies

- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 40.4.0 → 40.5.0 (minor)
- **react-dom**: 19.2.0 → 19.2.8 (patch)
- **react**: 19.2.0 → 19.2.8 (patch)
- **minimatch**: 9.0.9 → 10.2.6 (major)

## [0.5.0] - 2026-08-28

### Added

- **The doc service generates and serves the documentation site.** It runs the site generator over a template it
  ships, publishes the result to the object storage and serves it - one tree per environment, with an
  environment switcher, offline search, `llms.txt` and diagrams rendered from their source in the browser.
- **Documentation sites are configured** under `jeap.doc.sites`; an instance that configures none gets the
  `default` site. A build is asked for by an upload and by a schedule, runs once per site across all instances,
  and is recorded in `documentation_build` - the newest successful row *is* the published site.
- **A site administration API** under `/api/sites`: `POST /api/sites/{site}/builds` asks for a site to be
  published, and the `GET` endpoints answer what each site is configured to do, what is pending, what is running
  and what has been built. Asking is not building - the ask leaves the same collapsing request an upload leaves,
  recorded as the new `MANUAL` build trigger. Two new roles: `<system-name>_@sites_#admin` for the ask and
  `<system-name>_@sites_#read` for the reading.
- **The site search is scoped to the environment being read.** The index is split one part per environment and
  the search box takes the part from the page it is on, so a query answers with the tree the reader is in
  instead of with the same page once per environment. The search page carries a selector for changing it.
- **Meters for the uploads and the builds** under `jeap.doc.*`, with the alarms in `docs/observability.md`.
- New pages: [Generation](docs/generation.md), [The site image](docs/site-image.md),
  [Observability](docs/observability.md), [Operating the bucket](docs/operating-the-bucket.md).

### Changed

- **An instance that is stopped gives up its build instead of being cut off**: the generator is destroyed, the
  build is recorded as `ABORTED` rather than `FAILED`, its lock is given back and it is asked for again. A build
  left behind by an instance that was *killed* is picked up as `RECOVERY` - once, so it cannot become a crash
  loop. In-flight requests are finished on shutdown (`server.shutdown=graceful`).
- **Everything outside `/api` is now the documentation site**, served to anyone who can reach the service, and
  the Content Security Policy allows what the site generator emits (`'unsafe-inline'`, `'wasm-unsafe-eval'`,
  `worker-src 'self' blob:`). An instance that overrode the policy has to follow.
- **The domain no longer depends on a metrics library, on Jackson or on a JSON format.** The meters moved into a
  new `jeap-doc-metrics` adapter; writing what the site template reads moved into `jeap-doc-sitegenerator`. An
  instance that lists the modules by hand has to add `jeap-doc-metrics`.

### Fixed

- **An upload naming a site the instance does not configure is rejected** rather than stored and published
  nowhere: `400 UNKNOWN_SITE`, naming the sites that do exist.

### Security

- **The site template's transitive npm dependencies are pinned past their advisories** through `overrides` in
  `package.json`. `image-size` has no fixed release at all - why that is not exploitable here is written down in
  `.trivyignore`.

### Requires

- **A stop timeout above the shutdown budget on the platform**: `stopTimeout: 90` on ECS,
  `terminationGracePeriodSeconds: 90` on Kubernetes. The ECS default of 30 seconds turns the shutdown into a
  kill. See [Generation](docs/generation.md).
- **Node and the site template's dependencies in the image.** The service does not start without them, nor when
  they were installed from a different lockfile than the one it carries. See
  [The site image](docs/site-image.md).
- **Node 24, Docker and Chrome to build this repository** - the site is really generated and really driven in a
  browser by the tests.

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 40.2.0 → 40.4.0 (minor)

## [0.4.0] - 2026-08-26

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 40.1.0 → 40.2.0 (minor)

## [0.3.0] - 2026-08-25

### Added

- Uploaded documentation is recorded in PostgreSQL and its bundle stored on S3, left `PENDING` for the
  documentation generator; a nightly job removes uploads older than 14 days, the bundles by a lifecycle rule.
- `GET /api/uploads/docs/{uploadId}` answers what became of an upload of the own system.

### Changed

- **The upload moved to `PUT /api/uploads/docs/{uploadId}`**, answers `201` when it stored a bundle, and is
  idempotent in its upload id - what a retry does is described in [Uploads](docs/uploads.md).
- **`Content-Length` is mandatory** (`411` without it), a bundle may be 50MB by default, and an upload is
  authorized against the `uploads` resource: `<system-name>_%<system>_@uploads_#write`.

## [0.2.0] - 2026-08-24

### Dependencies
- **ch.admin.bit.jeap:jeap-spring-boot-parent**: 40.0.0 → 40.1.0 (minor)

## [0.1.0] - 2026-08-21

### Added

- Initial version of the jEAP Doc Service: ports-and-adapters module structure, REST API with OpenAPI and an
  endpoint receiving a documentation set, semantic role authorization restricting a system to its own
  documentation, S3 object storage with a startup check of the bucket, and the PostgreSQL connection with Flyway.
