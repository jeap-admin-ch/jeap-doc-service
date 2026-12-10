# Architecture repository adapter guidance

Read [architecture import](../docs/architecture-import.md) and
[shared upstream guidance](../jeap-doc-upstream/AGENTS.md) before changing replication.

- Keep this upstream's routes and payload parsing here. Expose domain records through the ports,
  not upstream DTOs or JSON nodes.
- Model requests are unconditional; artifact and message-version resources are revalidated with
  entity tags. Do not assume a published message version's derived metadata is immutable.
- Use the existing upstream support for transport, conditional responses and retry behavior.
- Keep database-schema and OpenAPI parsing here, behind `ArchitectureArtifactContent`, not in
  templates or the generic site generator.
- Preserve complete-response validation and the distinction between a missing response and an
  authoritative empty model. Follow the documented handling of mismatched system identities.
- Identify message-version resources by their addressed identity, not index grouping. The same
  resource can occur more than once in an upstream index.
- Keep slug derivation and collision decisions in the domain importer.

Cover changed payload shapes and conditional-request behavior in adapter tests. For changes to
what gets stored or removed, also exercise the domain import and persistence tests.
