# arc42 template guidance

Read [structure templates](../docs/structure-templates.md) and
[generation](../docs/generation.md) before changing chapters or generated pages.

## Boundaries and attribution

- Depend on the domain, Markdown helper and Spring Boot starter for auto-configuration.
  Do not add a JSON mapper, HTTP client, template engine or site-generator dependency.
- Keep arc42-specific rules here. Generic callers discover `StructureTemplate` beans and must
  not name this implementation.
- Receive parsed artifacts as domain records. Upstream schema and OpenAPI parsing belongs
  in `jeap-doc-archrepo`.
- Preserve arc42's CC BY-SA attribution in `NOTICE`, this module's README and Javadoc, and once
  per generated system at the foot of chapter 1. Do not repeat it on every page.

## Pages and diagrams

- Write through `MarkdownWriter` and `Md`; follow the
  [Markdown guidance](../jeap-doc-markdown/AGENTS.md).
- Use `DocumentationPaths` and model `slug()` values. Do not derive slugs in a template.
  Return reaction documentation links only for pages this template actually writes.
- Keep template chapter declarations, reserved generated names and generated sibling ordering
  consistent. Upload validation and generation read the same declarations.
- Use the custom-page writer for uploaded content. A template does not parse uploaded page bytes.
- Escape PlantUML labels through `PlantUmlViews.escaped`, including brackets. Build diagram
  links through `GenerationContext.diagramLink` so base URL and environment are included.
- Key component boxes by system and component identity, not display name.
- Preserve explicit subject and relation colors unless the requested change alters that design.
- Carry new diagram bounds through `DiagramLimits` and startup validation in `GeneratorProperties`.
  Disclose every reduction on the page. Use `DatabaseSchema.Entries` for grouped-table and shard
  references; do not derive their identities again or link readers to the upstream's internal API.

## Tests

When generated diagram syntax changes, update the corresponding fixture in `SiteBrowserTestBase`
and exercise it through `SiteTemplateBrowserIT`. Assert the diagram's expected content, not any
SVG, and keep a deliberately invalid diagram to prove the failure check works.
See [web guidance](../jeap-doc-web/AGENTS.md) for browser prerequisites.
