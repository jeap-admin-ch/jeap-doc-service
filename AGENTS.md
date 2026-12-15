# Agent guidance

The jEAP Doc Service receives documentation uploads, stores their metadata in PostgreSQL and their
content on S3, generates documentation sites, and serves them. It uses Java 25 and
`jeap-spring-boot-parent` (Spring Boot 4).

This file holds repository-wide instructions. Before changing a module, read its `AGENTS.md` if
present. Read the relevant pages in the documentation map below for behavior and configuration.
The [architecture](docs/architecture.md) describes all modules and their responsibilities.

## Build and test

Run commands from the repository root.

### Prerequisites

- Java 25 for Maven builds.
- Node 24 on `PATH` for site generation and web integration tests; use `nvm use 24` where available.
- A running Docker daemon for Testcontainers integration tests.
- Installed Chrome for browser tests. Missing prerequisites must fail, not silently skip tests.

The site module packages resources into a jar; its Maven build does not run npm. The site-generator
and web integration-test phases install the site's npm dependencies. See
[the runtime image](docs/site-image.md) when changing Node, browser or packaging requirements.

### Quick feedback

Run tests at the layer that changed. These commands do not start Docker or Chrome:

```bash
# Site models: viewer state, graph traversal, sharing, excerpts; no npm install needed
node --test 'jeap-doc-site/src/test/js/*.test.mjs'

# Domain tests, including dependencies from this checkout
./mvnw -pl jeap-doc-domain -am test
```

### Integration tests and reactor dependencies

**A module-only `-pl` build uses installed jars for modules outside its reactor.** Changes in the
domain or site module are not visible to a web-only build until those jars are rebuilt and installed.
After cross-module edits, install the reactor first. Use a clean build after switching branches or
removing classes, because generated sources under `target/delombok` can be stale.

```bash
# Rebuild and install the reactor; compile test sources without running tests.
# -DskipTests does not skip them: the jEAP parent sets both plugins' skip flags from these properties.
./mvnw clean install -Dskip.surefire.tests -Dskip.failsafe.tests -DskipSiteInstall

# Then run an affected integration test, or one method
./mvnw verify -pl jeap-doc-web -Dit.test=UploadApiIT
./mvnw verify -pl jeap-doc-web -Dit.test=UploadApiIT#upload_whenWriteRoleForAnotherSystem_thenForbidden

# Full build, including Testcontainers, real site generation and browser tests
./mvnw verify

# Build without compiling or running tests
./mvnw install -Dmaven.test.skip=true
```

`.mvn/maven.config` builds independent modules in parallel (`-T4`), so their console output interleaves;
the test reports under each module's `target/` stay separate. Add `-T 1` to debug a build sequentially.
The order of `<modules>` in the root POM is the parallel schedule; keep the site generator right after the domain.

Rendering and publication changes need the affected integration tests, not only model tests.
Browser tests run against the service so its security headers apply. Read
[the web test guidance](jeap-doc-web/AGENTS.md) when changing browser fixtures or assertions.
Run the full reactor verification for wiring or cross-module code changes.

### Dependency changes

Regenerate the third-party license list after changing dependencies. Build the whole reactor first;
`license.force=true` is required to refresh the list.

```bash
./mvnw install -Dmaven.test.skip=true
./mvnw org.codehaus.mojo:license-maven-plugin:aggregate-add-third-party -Dlicense.force=true
```

## Architecture boundaries

- Business logic belongs in `jeap-doc-domain`; technology belongs in an adapter.
  An adapter must not depend on another adapter.
- Keep the domain free of storage drivers, web APIs, JSON mappers, metrics and locking libraries.
  Infrastructure is reached through ports in `ch.admin.bit.jeap.doc.domain.port`.
- Controllers call domain services, not repository ports.
- Keep shared upstream HTTP behavior in `jeap-doc-upstream`, not copied into individual adapters.
  Read its [guidance](jeap-doc-upstream/AGENTS.md) when changing an upstream client.
- Keep upstream payload parsing in the corresponding adapter. Templates receive domain records;
  they do not parse database schemas or OpenAPI payloads.
- `StructureTemplate` and `ContentSource` are plugin points, not driven ports. Add implementations
  through modules and beans; generic callers must not name a particular implementation.
- Keep arc42-specific behavior in `jeap-doc-template-arc42`, not the generic site generator.
- Generate Markdown through `MarkdownWriter` and `Md`. Do not add a raw-output escape hatch.
  `jeap-doc-markdown` must remain dependency-free.
- HTML parsing belongs only in `jeap-doc-html`, behind `HtmlText`.
- Use Jackson 3 (`tools.jackson`) for JSON processing.

When adding a driven port, account for both the full application context and partial test contexts.
`DocServiceWiringIT` discovers public, non-sealed port interfaces automatically. Add required stubs
to the test application of the persistence shutdown test; do not add a manual port list.

## Cross-cutting safety rules

Read [security](docs/security.md) before changing content rendering, serving or authorization.

- Treat uploaded content and upstream text as untrusted. Preserve raw-HTML escaping before
  directive rendering, and never turn page text into executable markup.
- Preserve the microsite sandbox in both HTTP responses and iframe attributes.
  Never grant `allow-same-origin`.
- Public provenance and live status come from `DocumentationProvenance`. Do not expose instance
  names, bucket names, object prefixes, upstream URLs or failure reasons through public pages or APIs.
- Use `DisplayReads` only for reads that show or serve data. Decisions that build, import, upload
  or delete must not depend on a read replica.
- Validate meaningful configuration at startup. Keep unknown configuration properties tolerated:
  never set `ignoreUnknownFields = false`, because configuration may precede the software rollout.
- Use `SitePartition` to resolve parts; do not infer them from paths, systems or environments.
  Request-time part resolution must not read the architecture model.
- Resolve browser URLs against the site's base URL, including its context path and site prefix.
  Cross-part navigation must load a page rather than use a router that knows only one part.

## Testing conventions

- Use domain unit tests for business rules, adapter integration tests for infrastructure, and
  web integration tests for endpoint contracts and rendered behavior.
- Assert the required outcome, not a proxy: a diagram's expected text rather than any SVG,
  this build's completion rather than activity in a shared queue.
- New API problem codes need endpoint coverage. New driven ports need real-context wiring coverage.
- For changes spanning modules, check the tests of consumers and partial contexts too.
  A passing module test does not prove that the application starts.
- Keep browser fixtures in step with generated syntax. A test of hand-written old syntax cannot
  validate a new generator construct.

## Code and writing conventions

- Use American English, plain language and short sentences in comments, Javadoc, documentation and changelogs.
- Comment only a non-obvious reason. Public-type Javadoc should explain the purpose briefly.
- Use invented names such as `orders`, `shipping` and `catalog`. This repository is public:
  no customer landscape names, internal hosts, credentials or personal data belong in examples or tests.
- Keep Jira keys and acceptance-criteria numbers out of code and documentation. Commit messages
  are the exception.
- Name API representations with the `Dto` suffix. Keep framework components named for their role.
- Do not name methods, fields or variables `record`, `var`, `yield`, `sealed` or `permits`.
- Represent unknown values separately from zero, empty or a real enum value.
- Preserve specific domain exceptions when recording failures; do not replace them with a generic
  infrastructure error.
- Align columns in hand-written Markdown tables. Do not pad generated tables or placeholder tables.
- Keep the existing Sonar exceptions: `java:S135` for guard-clause `continue`s, and `java:S1192`
  where `arc42` is a label distinct from the template ID.

## Logging and metrics

Log and count each outcome once, at the layer responsible for it.

| Level   | Use                                                                             |
|---------|---------------------------------------------------------------------------------|
| `ERROR` | Operator action is required: infrastructure failure or a defect                 |
| `WARN`  | A caller's mistake, or a situation worth noticing without operator action       |
| `INFO`  | Normal business activity, including an upload retry while an attempt is running |
| `DEBUG` | Diagnostic detail or a cause already reported elsewhere                         |

Upload logs name the pipeline's upload ID first, then the internal ID when available, and the subject.
`UploadExceptionHandler` logs rejected uploads; the domain records their state.
`UploadExceptionHandlerTest` defines the problem-code levels.

Build work runs inside a closed `BuildLogContext` scope. Pass that context explicitly to child
threads such as the process-output pump; thread pools must not retain a previous build's identifiers.

## Documentation map

After changing behavior, read the corresponding pages and update what no longer matches.
Search for renamed identifiers, but also check promises whose wording contains no code identifier.
Keep `README.md` short and link to `docs/`; published pages must be valid MDX.

| Changed area                                      | Read                                                                                          |
|---------------------------------------------------|-----------------------------------------------------------------------------------------------|
| API paths, parameters, responses or problem codes | [API](docs/api.md)                                                                            |
| Upload state, retries, storage or cleanup         | [Uploads](docs/uploads.md)                                                                    |
| Upload structure or ordering                      | [Validation](docs/upload-validation.md), [custom documentation](docs/custom-documentation.md) |
| Properties, defaults or provisioning              | [Configuration](docs/configuration.md)                                                        |
| Modules, ports or dependencies                    | [Architecture](docs/architecture.md)                                                          |
| Roles, authorization or untrusted content         | [Security](docs/security.md)                                                                  |
| Builds, triggers, publication or shutdown         | [Generation](docs/generation.md)                                                              |
| Architecture replication                          | [Architecture import](docs/architecture-import.md)                                            |
| Reaction snapshots, viewers or links              | [Reaction graphs](docs/reaction-graphs.md)                                                    |
| Governance replication or pages                   | [Governance import](docs/governance-import.md), [governance site](docs/governance-site.md)    |
| Deployment-log replication or details             | [Deployment-log import](docs/deployment-log-import.md)                                        |
| Deployment site pages, links or limits            | [Deployment site](docs/deployment-site.md)                                                    |
| Search indexing or navigation                     | [Search](docs/search.md)                                                                      |
| Metrics or alarms                                 | [Observability](docs/observability.md)                                                        |
| Runtime image                                     | [Site image](docs/site-image.md)                                                              |
| Object storage lifecycle                          | [Bucket operations](docs/operating-the-bucket.md)                                             |
| Templates, chapters or page paths                 | [Structure templates](docs/structure-templates.md)                                            |

Update `CHANGELOG.md` when the change affects the service's published behavior.

## Commits

Commit messages start with the story's Jira ID, followed by a short description:
`<Jira ID> <message>`. Ask for the ID when it is unknown; do not commit without one.

## Maintaining agent guidance

- Keep this root file around 150-250 lines, focused on cross-cutting rules and working commands.
- Put module-specific advice in that module's `AGENTS.md`; read it only when working in that area.
- Reference `docs/` for behavior and explanations instead of copying them here.
  Short critical constraints may remain directly in agent guidance.
- Give each detailed rule one home. Link to it from other modules when a change crosses the boundary.
- Add advice only for a non-obvious, recurring risk. Prefer a short rule, its reason and a code or
  test pointer over an incident narrative.
- Check guidance against the current code. Remove obsolete history and resolve contradictions
  rather than appending another exception.
