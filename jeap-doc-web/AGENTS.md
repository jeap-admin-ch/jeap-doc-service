# Web guidance

Read [API](../docs/api.md), [security](../docs/security.md) and [uploads](../docs/uploads.md)
before changing endpoint contracts or authorization.

## API structure

- Keep endpoint families under `web/api`, with one subpackage per resource kind where needed.
  Keep family-internal components package-private and only shared helpers public.
- Use the family's paths class for routes, such as `UploadPaths`, `SiteApiPaths` or `UiApiPaths`.
  A new upload kind gets its own segment, parameters and subpackage.
- Bind upload parameters in DTOs, but keep their rules in the domain. Preserve kebab-case names
  and rejection of unknown parameters through `UploadParameterInterceptor`.
- Controllers call domain services. Build endpoints request work through `DocumentationBuildTrigger`
  and return acceptance, rather than starting a build themselves.
- Preserve the distinction between system upload roles, site upload roles and site administration.
  A single system's grant must not authorize work for the whole site.
- Keep browser-readable data under the open, read-only `/ui-api` chain (`GET` and `HEAD`).
  Do not carve unauthenticated exceptions into the bearer-protected `/api` chain.
- Never answer below `/ui-api` what the open sites do not show. An answer over imported data must be
  empty while no configured site publishes that data; see [security](../docs/security.md).
- `UploadExceptionHandler` logs rejections once. Caller mistakes are `WARN`; an attempt already
  running is `INFO`. Add new problem codes to `UploadExceptionHandlerTest` and endpoint tests.
- Count only pre-domain rejections in the handler; the domain measures outcomes it processes.
- Derive Tomcat's swallow-size limit from the upload limit through
  `UploadSwallowSizeEnvironmentPostProcessor`, not a second independently configured value.

## Serving content

- Preserve the sandbox on every microsite response, including directly opened files.
  `Access-Control-Allow-Origin` belongs only to the microsite prefix.
- Keep document-like uploaded files such as SVG sandboxed through `SiteHeaders`.
- Preserve the site's base URL and part routing. Do not introduce reserved names for site IDs;
  the site's prefix contains them.
- New public fields must follow `DocumentationProvenance` and its disclosure tests.

## Integration-test isolation

- Web integration tests share a database and bucket. Give each class its own site when it writes
  builds, requests or locks, configured through `@DynamicPropertySource`.
- Assert the rows or parts that belong to the test's context, not global row counts.
  Use `DocumentationParts.of(site)` where appropriate.
- Keep the test security starter's permit-all chain disabled in `DocServiceIntegrationTestBase`.
- `MockMvc` does not exercise servlet-container transport behavior. Check the container
  configuration for transport limits, and state what the mock request does not verify.
- Changes to ports must keep `DocServiceWiringIT` and the persistence shutdown contexts working.
- Failsafe runs the classes in several JVMs (`web.it.forkCount` in the pom), each with its own
  containers, contexts and fixture builds; inside a JVM they run one after another. Do not enable
  JUnit's in-JVM parallel execution: the browser, the fixtures and the `@AfterAll` clean-up are static.
- Keep a class to about a minute. One fork runs a class from start to end, so a longer class becomes
  the suite's long pole; split it by topic, as `ReactionViewer*BrowserIT` do. Keep the parts direct
  subclasses of the fixture base: an extra superclass level changes the context cache key.

## Browser tests

Read the root build instructions before module-only runs: the site and domain jars must contain
the current checkout. Node 24, Docker and Chrome are prerequisites, not reasons to skip a suite.

- Run against the service, not a separate static server, so CSP and serving headers apply.
- Keep minification on for the `SiteBrowserTestBase` fixture, so the browser runs the scripts an instance
  serves. Runner builds in tests switch it and `perf-log` off in the test `application.yml`.
- Use installed Chrome with `setChannel("chrome")` and `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD`.
- Keep fixtures in `SiteBrowserTestBase` aligned with generated syntax.
  Test new diagram constructs in `SiteTemplateBrowserIT`, including a deliberately invalid control.
- Assert expected diagram content, not a toolbar SVG. For shell-index changes, reach the page
  through the index rather than opening its URL directly.
- Do not hold a diagram element across a re-render. Scroll and wait together in `page.waitForFunction`.
- An `evaluate` must not return a Cytoscape object. Setters such as `cy.zoom(x)`, `cy.panBy(...)` or
  `node.position(...)` return the instance or a collection, and Playwright serializes all of it: seconds of
  work and gigabytes in the tab, which crashes it under load. Use a block body, `el => { el._cyreg.cy.zoom(x); }`.
- Exercise query-dependent frame and link attributes in light mode as well as dark mode.
- For asynchronous link decoding, use `page.waitForCondition` around an awaited `page.evaluate`
  rather than relying on a Promise's truthiness in a `waitForFunction` predicate.
- Preserve the coverage for raw HTML escaping, details, grouped tables, table controls and chapter
  contents when changing their plugins or themes.
