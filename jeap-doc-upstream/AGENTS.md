# Shared upstream support guidance

This module owns common HTTP behavior for the architecture, reaction-observer, governance and
deployment-log adapters. See [architecture](../docs/architecture.md).

- Keep this module independent of the domain. It contributes no beans, auto-configuration or
  configuration properties.
- Keep client credentials, conditional requests, bounded reads, redirect handling, origin-based
  content URL resolution and retry classification here rather than duplicated in adapters.
- Preserve upstream entity tags verbatim. Whether a resource is requested conditionally belongs
  to that upstream's contract, not an assumed immutability rule.
- Keep response-size bounds effective while streaming, not only after loading a body.
- Do not follow redirects or weaken the content-URL origin checks.
- Keep `UpstreamException` and its retry classification consistent across consumers.
  Adapters own their routes, payload records, property binding and domain-facing messages.

Changes here affect all four adapters. Run the relevant consumer tests as well as this module's
tests; do not prove a shared policy against only one upstream.
