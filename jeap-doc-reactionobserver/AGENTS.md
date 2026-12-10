# Reaction observer adapter guidance

Read [reaction graphs](../docs/reaction-graphs.md),
[architecture import](../docs/architecture-import.md) and
[shared upstream guidance](../jeap-doc-upstream/AGENTS.md).

- Fetch one complete environment snapshot through `FULL_REACTIONS`. Never assemble it from
  independently fetched subject graphs.
- New imports use `/api/v2/graphs` and `observer-v2`. Keep stored V1 snapshots readable until a
  successful replacement.
- Validate the complete snapshot before replacement. Invalid or failed responses keep the stored
  graph; a valid empty graph replaces it immediately.
- Keep `sourceFormat` in the stored envelope and alongside the entity tag. Never reuse a tag
  across formats, or when format metadata is missing.
- Preserve opaque identity namespaces. V2 interfaces use `INTERFACE` independently of `nodeType`;
  retain unknown interface types and superseded reactions.
- Preserve authoritative V2 ownership and disclose unknown ownership rather than guessing it.
  PREDECESSOR relationships are history, never execution flow.
- A missing median is invalid, not zero.
- Return the domain's typed reaction model. Browser nodes/edges and JSON publication belong in
  the site generator.

Changes to format compatibility need cases for stored V1, new V2, conditional tags, invalid
snapshots and authoritative empty snapshots, not only a successful current-format response.
