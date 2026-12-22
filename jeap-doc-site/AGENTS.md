# Site application guidance

This module packages the site application as jar resources. Its Maven build does not run npm.
Keep its Node engine compatible with Node 24. See [site image](../docs/site-image.md).

Site sources live under `src/main/resources/site/`. Viewer modules are in its
`src/components/ReactionViewer/` directory.

## Rendering and navigation

Read [security](../docs/security.md), [generation](../docs/generation.md) and
[search](../docs/search.md) when changing rendering or navigation.

- Keep `remark-escape-raw-html` before plugins that create elements. Details, grouped tables, cell
  tones and reaction views accept only their known directives or fence metadata, never arbitrary
  page HTML or attributes. A cell tone takes only the tones `remark-cell-tone` lists.
- Render labels as text. Table controls may move existing nodes and highlight text nodes, but
  must not build markup from page text or mutate React-owned viewer tables. The one exception is a
  table a component renders exactly once and passes to `enhanceTable`, as `DeploymentStage` does;
  it must never render that table's rows again.
- Keep tables with body row spans or column spans out of ordinary sorting and filtering.
- Resolve links and frame URLs against the site's base URL, not the host root.
  Cross-part links and search hits need a page load, not client-side routing.
- Render query-dependent attributes after mounting. Exercise these paths in light mode too.
- Use `src/data/searchFacets.mjs` for Pagefind filters and counts. Preserve `any` semantics within
  a group and omit fully selected groups so records without that facet remain visible.
- On the search page, the environment switcher changes `env` in the query, not the path.

## Reaction viewer entry points

Read [reaction graphs](../docs/reaction-graphs.md) for the interaction and link contracts.
Do not duplicate that feature specification here.

- `ReactionViewer/model.mjs` owns graph identity, grouping and projection, separate from layout.
  Preserve system boundaries, opaque identities and unknown ownership. Deduplicate reaction
  contributions before summing bundles; PREDECESSOR is not an execution edge.
- Keep visibility actions in `visibility.mjs`, exploration in `exploration.mjs`, and semantic
  actions in `history.mjs`. Each action returns a complete new state.
- Keep collapsed and explicitly hidden reactions distinct. Group containment is not a flow edge,
  and pin boundaries must hold for subgraph hiding in both directions.
- Message entries remain restricted to their selected interface regardless of pins or expansion.
  Outgoing group actions must not select sibling reactions or unfold the group.
- Selections track reactions and flow edges separately. Reaching a reaction must not implicitly
  expose all its interfaces.
- Preserve the Reset baseline through undo. Entry selections replace it; focus does not.
  Presentation-only changes do not create semantic history.
- Local search uses the semantic projection, not the viewport. Locating a result must not alter
  pins, layout or history. Keep Explorer entry search distinct from local search.
- Keep path selection exclusive to the standalone Explorer. Its entry/path tab drafts must not
  change the graph until the corresponding action is applied.

## Loading, fallback and navigation

- Share snapshot requests, but allocate layout and canvas only when a viewer approaches the
  viewport. Disconnect observers on activation and unmount; preserve activated state offscreen.
- Sites without environments must not mount the viewer or fetch a graph.
- Hide the adjacent generated fallback table only while that viewer's live table is present.
  Keep fallback content readable without JavaScript and after loading failures.
- Navigation requires the shell's published Explorer marker and route, not only build-time
  configuration. Preserve the shared availability cache, expiry checks on navigation and
  session-storage scoping; do not add polling.
- Opening a shared link activates and scrolls to the addressed viewer once, after preceding
  viewers have settled. Ordinary rendering and automatic address changes must not scroll.

## History and shared links

- Keep durable semantic references separate from snapshot-local reaction or group IDs.
  Local IDs may disambiguate only with the exact snapshot hash and validated signature.
- Resolve interface references by unique semantic identity, not a potentially reused upstream key.
  Missing or ambiguous identities must fail rather than select a replacement node.
- `sharing.mjs`, `linkState.mjs` and `linkCodec.mjs` own replay and encoding. Preserve accepted
  versions, their replay semantics, the URL/decoded-size/step bounds and atomic restoration.
- Cancel stale asynchronous encodings and restorations when state or ownership changes, or on
  unmount. Validate the addressed viewer before resolving its targets.
- `addressUpdates.mjs` owns automatic updates. Preserve last-interacted-viewer ownership;
  initial/offscreen rendering must not publish an address.
- Replace browser history without notifying the router. Sharing must not reset viewers or discard
  local undo history, and automatic updates must not copy to the clipboard.
- Recalculate layout when restoring a link and apply its viewport instead of fitting it.
  Preserve node positions on ordinary redraws and the temporary lower zoom bound for large views.
- `source.mjs` exports readable JSON with consistent local references. Preserve actual identities
  and text values; never strip escaping from serialized JSON.
- Show copy success only after clipboard success. Keep feedback accessible, transient and
  dismissible; errors take precedence. Feedback text must not intercept canvas clicks.

## Tests

From the repository root, run `node --test 'jeap-doc-site/src/test/js/*.test.mjs'` for state,
traversal and sharing changes. It needs no npm installation. The Maven build runs every
`*.test.mjs` file there, so a new test file needs no wiring.

For rendering, navigation, plugin or interaction wiring changes, also run the affected tests in
`jeap-doc-web`. Follow its [browser-test guidance](../jeap-doc-web/AGENTS.md) and reinstall the
site jar first using the root reactor commands. Model tests alone do not prove browser behavior.
