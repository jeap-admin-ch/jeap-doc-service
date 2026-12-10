# Markdown guidance

This module is a dependency-free syntax helper. Keep domain types, template logic, parsers and
frameworks out of it. See [architecture](../docs/architecture.md).

## Escaping

- Keep `Markdown` construction restricted to the escaping factories on `Md`.
  Do not add `MarkdownWriter.raw(String)` or another bypass.
- Escape pipes in table cells, not in `Md.text`; context-free escaping would escape them twice.
- Guard block-opening syntax where fragments begin a line. If list items or admonitions gain
  callers with untrusted leading text, apply `withoutOpeningABlock` there too.
- Preserve leading-whitespace handling in `Md.text`, including tab columns.
  Put separators in `Md.sentence` patterns or `Md.joinWith`, not `Md.text(" ")`.
- Use `Md.link` for paths the service constructs and `Md.linkOrCode` for upstream URLs that
  may be invalid. A bad external URL must not fail a part's generation.
- Fence bodies need their own language-specific escaping. Markdown escaping does not make
  PlantUML text or links safe.

## Structured output

- Emit supported directives for folds and grouped tables, not raw HTML.
- Keep emitted syntax aligned with the corresponding site remark plugin.
  Read [site guidance](../jeap-doc-site/AGENTS.md) when changing that contract.
- Do not align generated tables or tables whose values are placeholders.

Cover changed escaping contexts with focused unit tests. New rendered constructs also need a
browser fixture and test through the service; see [web guidance](../jeap-doc-web/AGENTS.md).
