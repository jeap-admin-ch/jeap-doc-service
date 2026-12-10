# Domain guidance

Read [architecture](../docs/architecture.md) for package boundaries. The root build instructions
include a domain-only test command that builds dependencies from this checkout.

## Ports and model boundaries

- Keep `architecture` independent of `architecture.imports`. Page models must not know how they
  were fetched.
- Keep uploaded documentation and the replicated architecture model independent in storage.
  Combine them through the existing generation and deployment services.
- Public, non-sealed interfaces directly in `domain.port` are discovered as driven ports by
  `DocServiceWiringIT`. Nest resource handles inside their port, or use an appropriate sealed value
  type; do not accidentally declare another driven port.
- A new required port also needs a stub in the test application shared by `BuildShutdownIT` and
  the other persistence shutdown tests.
- When changing `DisplayReads`, update its persistence adapter and both `DisplayReadsUsageTest`
  and `DisplayReadsAdapterIT`. It must not be used by work that decides a write.
- Use `ObjectProvider` where plugin discovery permits no implementations. Do not make an optional
  plugin a required bean dependency.

## Uploads and custom documentation

Read [uploads](../docs/uploads.md), [validation](../docs/upload-validation.md) and
[custom documentation](../docs/custom-documentation.md) before changing this flow.

- Reuse `StructureValidation`, `ReservedNames`, `IgnoredPaths`, `MicrositeRules` and `OrderValidation`.
  The advisory endpoint, upload and generation backstop must not derive separate rules.
- Validate a received bundle before storing it. Preserve recording-before-reading and the absence
  of a transaction while streaming; `UploadTransactionBoundaryIT` covers the latter.
- Preserve idempotency and attempt ownership. A superseded attempt must not update the winning
  attempt's state or overwrite its objects.
- Parse and write front matter only through `UploadedFrontMatter`. Keep safe YAML construction
  and its bounds; do not introduce a line-based parser.
- Use `PageGroup` for chapter groups. Ordering references resolve within their own level, not
  across groups or between a group and its chapter.
- Keep HTML microsites when determining which chapters have custom content. They have no page
  rows; filtering only Markdown pages hides them.
- `SystemSitePartition` uses the union of documented and deployed subjects. Preserve the distinction
  between never deployed and deployed-then-removed in `CustomDocumentationDeployments`.
- Sites come from configuration, never from uploads. Do not add reserved names to site IDs;
  reserved service paths apply to environment routing instead.

## Builds and publication

Read [generation](../docs/generation.md) and [search](../docs/search.md) for the lifecycle.

- Route every build request through `DocumentationBuildTrigger`. A system-specific trigger also
  requests the shell, but only requests system parts the current partition still contains.
- Acquire the part lock before claiming its request, and claim before reading build inputs.
  Keep the build lock's minimum lease zero.
- Preserve the request's `forced` flag when collapsing requests. A manual build must not be
  skipped because its content digest is unchanged.
- Keep the runner's pass semantics: refill freed slots, reread pending work, and allow another
  request for a successfully built part. Do not repeatedly offer a locked or failed part in one pass.
  Preserve the existing request ordering and largest-part-first scheduling.
- Keep shared runner state safe for concurrent part builds. Close `BuildLogContext` scopes and
  propagate the context to threads started inside a build.
- Index once per site's publication, not once per part. Index failure is recorded and logged but
  must not fail the publication.
- Preserve the `DepartedParts` retention and empty-landscape guard. A partition containing only
  the shell is not evidence that every system was decommissioned.
- Failed builds remove only their own unpublished output. Cleanup must not delete an active
  workspace or a currently published part.

## Imports and reaction models

Read [architecture import](../docs/architecture-import.md) and
[reaction graphs](../docs/reaction-graphs.md).

- Builds consume stored snapshots, not live upstream clients.
- Keep the import order: landscape, successful import state, then build requests. The cache in
  `StoredArchitectureModel` relies on it; `ArchitectureModelImportStepTest` checks the order.
- Derive architecture slugs in the importer and pass them to the model. Refuse collisions and
  reserved index segments; templates must not derive replacement slugs.
- Keep `ObservedReactions` as typed interfaces, reactions, triggers, actions and predecessor
  relationships. Browser nodes and edges belong to the site generator, not the domain.
- Preserve opaque identities and unknown ownership. A missing median is invalid, not zero;
  PREDECESSOR is history, not execution flow.
- Index reaction ownership and destinations through `ReactionDocumentation`. Do not guess
  ambiguous components or include unrelated REST interfaces in a viewer's destinations.
