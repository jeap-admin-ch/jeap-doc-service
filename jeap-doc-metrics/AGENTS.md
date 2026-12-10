# Metrics guidance

Read [observability](../docs/observability.md) before changing meters, tags or outcome semantics.

- Keep Micrometer in this adapter, behind domain ports. Do not inject a domain service that
  already depends on the metrics port.
- Push runner-owned values through `BuildMetrics`, such as slot utilization, rather than reading
  `DocumentationBuildRunner` from the adapter.
- Count each upload or build outcome once. Pre-domain upload rejections belong to the web handler;
  outcomes processed by the domain belong to its metrics calls.
- Keep `part` off build timers; part counts would multiply series. Preserve the dedicated
  part-level reporting described in the documentation.
- Do not attribute container-wide memory readings to individual concurrent builds.
- Keep pass reporting in its log line rather than adding a pass meter.

Meter changes need checks of the complete application's wiring and the relevant outcome tests,
not only tests that register a meter directly.
