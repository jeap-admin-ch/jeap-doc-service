# Deployment Log Service adapter guidance

Read [deployment-log import](../docs/deployment-log-import.md) and
[shared upstream guidance](../jeap-doc-upstream/AGENTS.md) before changing replication.

- Keep this upstream's routes and payload parsing here. Expose domain records through the ports,
  not upstream DTOs or JSON nodes.
- Payloads carry entity tags unquoted; `ETag` headers carry them quoted. Quote a tag taken from a body
  before sending it in `If-None-Match`. `DeploymentLogUpstreamAdapterTest` checks the outgoing header.
- Read a deployment's day from its start time with the offset it was delivered with. Do not let JSON
  binding convert it to UTC first; the day would move.
- Refuse a whole index or day rather than dropping an entry. A day is replaced whole, so a
  deployment left out would be deleted.

Cover changed payload shapes in adapter tests. For changes to what gets stored or removed, also
run `DeploymentLogImportTest` and the persistence adapter tests.
