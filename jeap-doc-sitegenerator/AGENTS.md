# Site generator guidance

Read [generation](../docs/generation.md), [structure templates](../docs/structure-templates.md)
and [search](../docs/search.md) for publication and routing contracts.

## Sources and workspace

- Keep this adapter generic. Templates own chapter structure; content writers own source-specific
  pages. Do not add arc42 knowledge or source-specific port dependencies to `SiteSources`.
- `ContentWriter` returns source metadata and volatile provenance through `WrittenContent`.
  Keep serialization of the browser's data formats here, not in the domain or upstream adapters.
- Install the trusted site template over generated content. Remove top-level workspace entries
  belonging to neither content nor template; uploaded content must not add executable theme files.
- Preserve the restricted child-process environment, timeout and memory limits.
  `NodeProcess` must track and stop all concurrent children and propagate the build's log context.
- Use `BuildWorkspaces` for build and index workspace names and cleanup.
  Preserve active-build protection and the separate freshness rule for index workspaces.

## Paths, content and digests

- Use `SitePartition` and `DocumentationPaths`, not local derivations of parts or routes.
  `NumberPrefixes` owns filename-to-route stripping; front-matter slugs can be relative.
- Apply `CrossPartLinks` centrally after content is written. Keep broken-link checking enabled
  inside a part.
- Use the domain's upload rules as the custom-content backstop. Never implement another version
  of reserved-name or ordering validation.
- Use `ChapterOrder` and `PageGroup` for group ordering. Keep microsites when checking chapter
  availability, even though they have no Markdown page rows.
- Preserve existing `site.json` bytes when new metadata is not applicable. Optional keys must
  not force all unchanged parts to rebuild.
- Exclude only volatile provenance from `ContentDigest`. Keep actual content, including the
  shell's reaction graph, in the digest.
- The digest takes `GenerationFingerprint`, not the service version: never write the service
  version into content. Raise `GenerationFingerprint.RENDERING_EPOCH` when Java changes the output
  outside content and template, such as the generator's arguments or the template installation.
  Write what a publication records per part into the content as well, as the deployment link lookup
  is, so the digest sees it. Template, dependency and content changes need no bump.
- Put changing live status in the UI API, not a page or the digest's volatile exclusions.
  Published provenance and public status must come from `DocumentationProvenance`.

## Publication and search

- Files under `SharedAssets` must have identical bytes across parts. Do not move per-part data
  or search indexes into shared assets.
- Build the search index for the whole site. Publish a directory containing `pagefind/`, not
  that directory's contents, under a new index prefix.
- Preserve index retention for browsers using the previous manifest. Index failures must not
  undo a successful publication.

## Reaction publication

Read [reaction graphs](../docs/reaction-graphs.md) before changing this contract.

- `ReactionNetworkFiles` reads each environment snapshot once per part and passes the same value
  to `SystemPages`. Publish one graph JSON per environment through the shell, not system parts.
- Keep `ReactionEntry` inert metadata in a `reaction-view` fence. Do not emit raw MDX.
- Derive pages, tables, variants and navigation from the same full snapshot.
- The shell publishes `reaction-explorer.json` atomically with the graph and Explorer route.
  A system part must not write that marker or advertise availability from its own configuration alone.
- Ask templates for the documentation catalog through `SystemPages`. Keep template IDs and
  omit ambiguous destinations; do not invent template paths or repeat the catalog per viewer.

## Tests

Use the affected site-builder integration tests for generated output. Rendering and serving changes
also need the [web browser tests](../jeap-doc-web/AGENTS.md); a generated file alone does not prove
that a browser can use it. Reinstall reactor dependencies before running module-only tests.

Other test builds switch off `perf-log` and `minify` for speed. Keep both on for the shell build of
`DocusaurusSiteBuilderIT`: it is the build that proves the production options still produce a site.
