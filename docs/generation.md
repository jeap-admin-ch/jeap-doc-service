# Generating the documentation

The doc service does not only receive documentation, it publishes it: it runs the site generator over what it
knows, puts the result into the object storage and serves it. This page is about that half - what a build does,
what makes one happen, and what to look at when one does not.

## What a build is

A **documentation site** is one published whole: one navigation and one layout. Which sites exist is
[configuration](configuration.md#documentation-sites); each of them has its own **environments** - trees of the
same documentation showing the state of a different stage.

A site configured with `per-environment: false` has no environments: it is **one tree**, served at the site root.
The generator writes it to `content/tree` rather than to one directory per environment, and the site template
mounts it at the root - with no environment switcher, no banner and no environment in a search. Which parts it
has is its content source's: a static site and a governance site have only the shell, a deployment site a part
per system and per Jira project. Each of those parts owns a subtree of the one tree, as a system part does in a
site with environments.

**What a part contains is its site's content source's.** The documentation of the systems is what is described
below; a static site is its uploaded tree, written as it is, with a generated root page only where the tree brings
none - see [Configuration](configuration.md#where-a-sites-content-comes-from). Around either, the generator writes
the same site-level files: the page about the documentation, the branding, and what the site template reads.

**A site is not one build any more.** It is published as several, one per **part**, because one build of a whole
landscape stopped fitting: the memory a build needs grows with the pages it produces, and a site of eighteen
thousand pages needs more of it than any container is given. So the site is cut up, and the doc service serves
the pieces as one site.

| | |
|---|---|
| A **part** | What is generated, published and served as a unit: a set of whole URL subtrees of the site |
| The **shell** part | The site's own pages - the root page of each environment, the systems index, the page about the documentation - and whatever no other part claims |
| A **system** part | One system, in every environment of the site: `/systems/orders/`, `/dev/systems/orders/`, and so on |

A [deployment site](deployment-site.md#its-parts) is cut on another axis: a part per system of the Deployment
Log Service at `/systems/<slug>/`, and a part per Jira project at `/changes/<slug>/`.

A part is a whole URL subtree and not an arbitrary set of pages, and that is not a preference: a Docusaurus
build puts everything it emits under its own base URL, so a request has to resolve to exactly one part. The
files every part emits identically - the bundles under `assets/` and the site's own images under `img/` - are
published once for the whole site and served from there.

One run of the generator is a **build of one part**, and it is five steps:

```mermaid
flowchart TB
    Content[1 Write the part's content<br/>into the workspace] --> Digest[2 Hash it]
    Digest --> Same{Same as what<br/>is published?}
    Same -->|yes| Skip[Publish nothing.<br/>The generator is not started]
    Same -->|no| Template[3 Install the site template<br/>over the content]
    Template --> Generate[4 Run the site generator]
    Generate --> Publish[5 Publish the output<br/>and make it current]
```

**The hash is what makes a part per system affordable.** Writing a part's content is a fraction of a second and
generating its site is minutes, so the cheap half decides whether the expensive half runs at all. What is
hashed is the content itself - not the model it came from - so whatever a page is made of is covered: the
architecture model, a replicated artifact, an uploaded document, a generator that writes something differently.
Beside the content, the hash takes the [generation fingerprint](#what-a-release-rebuilds) - what the site
generator turns the content into - and not the version of the doc service. What is taken out of the hash first is
the build identifier and the timestamps
of generation, architecture import and reaction import, or two runs over documentation nobody changed would differ.
An environment-wide reaction import can advance because another system changed. That timestamp alone does not
rebuild an unchanged system part. The shell still hashes the complete reaction graph file, so changed graph
data is published.

These values are **provenance**: they say *this content is as of then*, which stays true for a part that is not
built again. Nothing else about a run is written into a page. Anything that would go stale in a page nobody
rebuilds - when the architecture repository was last read, whether the import is behind, when the schedule
fires next - is not generated at all but answered live, and fetched by the page that shows it. That is the rule
to follow when adding something a page says about the service: **provenance goes in the page's front matter
and into the volatile set; status is served beside the site.** The front matter is where it goes because the
site template renders it from there, the same way for a page the service generated and for one a team
uploaded - and nothing rewrites an uploaded page's body, so nothing can be added to it. Hiding a status value
from the hash instead would freeze the page that is meant to report a broken import, which is the one page
that has to keep working when one breaks.

The order of steps 3 and 4 is not a detail either. **The content is written first and the site template is
copied over it**, and everything at the top level of the workspace that is neither the content nor the
template's own is removed. The application that runs is therefore the template's, byte for byte and at every
depth, whatever was generated into the content directory - which is what will keep documentation uploaded by a
team from being able to become part of the program that builds the site.

### What a release rebuilds

A release regenerates a part only where it changes what the part is built from. The digest of a part takes its
content and a **generation fingerprint**: what the site generator turns that content into. The fingerprint is
computed once per instance, and logged while it starts, over:

- **the site template**, every file it installs: the application, its plugins, its configuration, its styles and
  the lockfile its dependencies are installed from. A dependency update therefore rebuilds every part;
- **the dependencies as installed**: npm's record of the installed tree (`node_modules/.package-lock.json`), where
  the image has one;
- **the major version of Node** the generator runs on. Its minor and patch releases do not change what the bundler
  emits;
- **whether the output is minified** (`jeap.doc.build.minify`);
- and a **rendering epoch**, a constant in `GenerationFingerprint` for what this service changes about the output
  in Java: the arguments the generator runs with, or how the template is installed. A release that changes one
  of those raises it, and every part is generated once. What a publication records per part beside its files is
  written into the content too, so the digest sees it: a deployment-site part writes the pages a deployment
  links to as `deployment-links.json`, beside `site.json`.

**Not the version of the doc service.** A release that changes only the backend regenerates no part whose
Markdown came out the same. A change of the backend that changes a page changes its Markdown, which the content
covers. So the version is not written into any page either: the footer of every page reads the running one live,
from [`GET /ui-api/service`](api.md#the-doc-service), and adds it after the sentence the build wrote. Without
JavaScript, or where the read fails, the footer names the service without its version.

The fingerprint also sees a change to the template on a developer machine, where a `SNAPSHOT` version stays the
same from one build to the next.

### What a part cannot check

Docusaurus checks every link against the routes of **its own** build, and the doc service builds it with
`onBrokenLinks: 'throw'` - which is what catches a generator bug. A link into another part is not one of those
routes, so it is written as `pathname://`, which renders a plain anchor and leaves the check. Inside a part the
check is exactly as strict as it was.

That is why a part per system carries **every environment of its system**: a page that exists on `dev` and not
on `prod` is the shape a generator bug takes, and keeping a system's trees in one build keeps that check.

## What is in a build

Two kinds of documentation end up on one site. A page is one or the other, never both.

|               |                                                                                                                                                                                                       |
|---------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **Generated** | Written by the doc service from the architecture model of the environment being built: what the systems are, who owns them, how they are decomposed, what they exchange. Rewritten whole on every run |
| **Custom**    | Written by the team that owns a system, next to its code, and uploaded by its pipeline. The generator never writes those pages and never reads their bodies - it copies them into the chapter their folder names |

A page says which it is. Its front matter carries `doc_status`, `generated` or `custom`, and where the content
came from; the site template renders that under the page, the same way for both. A page that would be half
generated is two pages instead.

**Two models are joined, per system, while a part is built.** The architecture model of the environment says
what the systems are; the documentation a team uploaded says what has been written about them. Nothing links
the two in the database, and a subject can be in either without being in the other:

| The system is in | What is built |
|---|---|
| both | The generated chapters, and the uploaded pages beside them |
| the uploaded documentation only | One page in chapter 1 saying the model does not hold it, and the chapters the team wrote |
| the architecture model only | The generated chapters, and nothing else |

The second of those is why a part exists for a system nothing has deployed: the site partition takes the union
of the two, or nothing would ask for that part to be built. See
[The documentation a team writes](custom-documentation.md).

### The structure template

Where a page is served follows from the **structure template** the documentation is organised by. The doc
service ships [arc42](https://arc42.org). A further structure template is a further module - see
[Structure templates](structure-templates.md) for what a template is and how to add one. The layout below is
what arc42 produces:

```text
/systems/                                                              every system, with its team
/systems/orders/                                                          what the system is, and its structures
/systems/orders/system-architecture/                                      arc42 for the system
/systems/orders/system-architecture/intro/                                1. Introduction and Goals
/systems/orders/system-architecture/context-and-scope/                    3. Context and Scope
/systems/orders/system-architecture/context-and-scope/system-context-view/
/systems/orders/system-architecture/building-block-view/                  5. Building Block View
/systems/orders/system-architecture/building-block-view/whitebox-view/
/systems/orders/system-architecture/building-block-view/components/orders-foo-bar-service/
/systems/orders/system-architecture/building-block-view/events/orders-payment-accepted-event/
/systems/orders/system-architecture/building-block-view/commands/orders-check-availability-command/
/systems/orders/system-architecture/runtime-view/                         6. Runtime View
/systems/orders/system-architecture/runtime-view/system-reactions/        what was observed reacting
```

**A component carries the same structure one level down**, below its own page and under a segment named for
what it describes there:

```text
.../components/orders-foo-bar-service/                                    the component, in the system's tree
.../components/orders-foo-bar-service/component-architecture/             arc42 for the component
.../component-architecture/intro/                                         1. Introduction and Goals
.../component-architecture/context-and-scope/                             3. Context and Scope
.../component-architecture/context-and-scope/context-view/                the component context view
.../component-architecture/building-block-view/                           5. Building Block View
.../component-architecture/building-block-view/database-schema/           the entity relationship diagram
.../component-architecture/building-block-view/rest-api/                  the API by group, and the Swagger link
.../component-architecture/building-block-view/messages/                  what it produces and consumes
.../component-architecture/runtime-view/                                  6. Runtime View
.../component-architecture/runtime-view/component-reactions/              what was observed reacting
```

Four rules follow, and an upload has to keep the first three too:

- **The chapter folder carries its arc42 number, the URL does not.** A chapter is the folder
  `5-building-block-view`, is served at `/building-block-view/`, and reads as *5. Building Block View* in the
  navigation. Links then survive a renumbering. A relative Markdown link between two pages of a repository
  still resolves once they are published.
- **A chapter with nothing in it does not exist.** The generator creates the four it has something to say
  about. A gap in the numbering means a chapter has not been written, not that it is empty.
- **A component lives inside the building block view.** A component is one of the blocks, so its documentation
  sits where the decomposition is described, next to the events and commands that flow between them. Its own
  chapters hang below its page, and the page links to them.
- **A message is documented under its name, kebab-cased.** `OrdersPaymentAcceptedEvent` is served at
  `.../events/orders-payment-accepted-event/`. Every message of the model gets its page: the segment is derived
  and checked by [the import](architecture-import.md#every-name-becomes-a-slug), which refuses a name that
  yields none, one that would be the listing of its group, and two that yield the same - so no page can be
  written over another. The building block view links to a group of messages only when the system defines
  one of that kind.

### The diagrams

A diagram is **fenced source, never an image**: the page carries the PlantUML and the site's plugin renders it
in the reader's browser, so a diagram stays searchable, diffable and readable as text. Nothing generates a
`.png` or an `.svg`.

Four pages carry one:

- **The system context view**, in *3. Context and Scope*, draws the system in the middle and every other system
  it exchanges something with around it. It is laid out **left to right**, because a star of two ranks is a
  narrow column that way and a wide ribbon the other way.
- **The level-1 whitebox view**, in *5. Building Block View*, carries at most **two** pictures of the same
  system: *Inside the system* - its components and what flows between them, and nothing else - and then one
  picture of what it exchanges outside. That second one is *With the neighbouring systems*, which adds every
  other system as a single box, or, where that is too large, *Across the system boundary*: only the components
  that exchange something outside, the neighbours, and the arrows between them. See
  [How much a whitebox picture draws](#how-much-a-whitebox-picture-draws).

- **The component context view**, in a component's own *3. Context and Scope*, draws that component in the
  middle of its system's package and, beside it, **every counterpart it exchanges something with as its own
  box** - the siblings inside its own system's package, the components of other systems inside a package for
  the system that owns each. Only the counterparts it exchanges something with: drawing all of a system's
  components would make the page that system's whitebox view. **A package is not a decomposition**, and the
  page says so: it holds the counterparts, never everything the neighbour has.

  A neighbouring system is **one box** in two cases - the architecture model names no counterpart component
  for it, or the bound on the boxes left no room to open it. An arrow then lands on that box, and two
  relations to different components of that system are one arrow carrying both sets of labels. Where the model
  names a component but not the system that owns it, the diagram has no box for it at all - a box outside
  every system would read as a component of no system - and the page names those separately, because their
  relations are on its table with nothing in the picture.

  Every box links to its own page, and so does every package: opening a neighbour must not cost the reader the
  way into that neighbour's own documentation. It is laid out **left to right**, because its shape is the
  context view's.
- **The entity relationship diagram**, in a component's *5. Building Block View*, draws an entity per table of
  the database schema its build published - the primary key columns above a separator, `*` for a column that
  cannot be null, `<<PK>>` and `<<FK>>` markers, and one arrow per foreign key.

**A component can be left out of the views.** One that matches
[`view-excluded-components`](configuration.md#the-architecture-model) is not drawn on the system context view,
the whitebox view or another component's context view, and no relations table there lists it. It keeps its own
pages, which say so, and its own context view shows what it exchanges.

**And so can a single relation.** An entry of
[`view-excluded-relations`](configuration.md#the-architecture-model) names a consumer, a provider, a method, a
path or a message type - all the fields it gives have to match - and that relation is drawn nowhere and listed
in no relations table. **It removes arrows and never boxes**: the components keep their boxes on every picture,
including the whitebox view of their own system, so the worst a wrong entry can do is hide a relation. The
component an entry names says on its own page that some of its relations are left out elsewhere.

It is for the traffic that is the platform's own plumbing rather than a component's architecture. Every
component uploads its database schema and its OpenAPI specification to the architecture repository, which put
the architecture repository on 37 context diagrams as a neighbour reached by nothing else - one true thing, said
37 times, in the place a reader goes to find out what a system talks to. Leaving the *component* out instead
would take the nine edges that are architecture with it.

A system left with no relation at all then gets no context chapter, by the same *no content, no page* rule as
everywhere else.

**Neither of the two reaches a counterpart column.** The **Callers** of an operation and the **Consumers** and
**Publishers** of a message are read from the relations and the contracts rather than from a view, so a
relation that is not drawn is still named where a reader asks who does this.

The whitebox page draws *Inside the system* only when the components of the system actually exchange something,
and the second picture only when something crosses the boundary. Otherwise the two would be the same boxes
twice. A system or a component that exchanges nothing gets
no context chapter at all, and a system with no component no whitebox page - see
[No content, no page](structure-templates.md#arc42).

**An arrow is labelled with what travels along it, up to a limit.** Above
[`max-edge-labels`](configuration.md#the-architecture-model) names, the arrow shows the count for its kind
instead - `5 Events`, `6 Commands`, `3 REST Calls` - and the page says so in a note. The names are never lost:
the **Relations** table of the whitebox page and the **Neighbours** table of the context view list every
relation with everything travelling along it, each linked to its message page where the system defines the
message.

The cap is not a matter of taste. The diagram engine lays a label out by recursion and overflows the browser's
stack at about sixty lines, and a diagram that fails to render is an error box on the page that fails no build -
so an arrow of a busy system has to be summarized for the diagram to exist at all.

### How much a whitebox picture draws

**A whitebox view is the one view whose arrows grow with the square of its boxes**: it is where components talk
to components. A context view is a star - one subject with its counterparts around it - so its arrows grow with
its boxes, and an entity relationship diagram and a reaction graph are bounded already. Twenty-five components
with 188 relations between them is a mat of lines with nothing for the eye to follow, whatever the engine, and
no subset of it is both readable and honest.

So a whitebox picture is drawn in one of three ways, by how many relations it would carry:

| Relations                                                          | How it is drawn                                                                                                                                                                                                  |
|--------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| up to [`max-detailed-edges`](configuration.md#the-architecture-model) | In full: an arrow per kind and direction, in its colour, carrying the names                                                                                                                                       |
| up to [`max-diagram-edges`](configuration.md#the-architecture-model)  | **Folded to its shape**: one grey line per pair of boxes, whatever travels between them - no kind, no colour, no name. A line keeps its arrowhead where the pair is joined one way, and loses it where both do  |
| above that                                                           | **Not drawn at all.** The page says so in a sentence naming how many relations there were                                                                                                                         |

Between the two sits the picture whose *shape* is worth seeing - which components are hubs, which corner of the
system is dense - while the names are what make it unreadable. A folded picture says underneath it how many
relations went into how many lines, because a grey line and a missing arrowhead are not self-explanatory.

**The page shows at most two pictures**: the decomposition where it is within the bounds, and then one picture
of the outside - the whole one where it fits, and the boundary one where it does not. Where neither can be
drawn the page is the tables, which carry every component and every relation whatever the pictures did.

**Every architecture diagram is laid out left to right**, and the spacing is about the engine's own defaults.
Tighter spacing takes several times the area off the largest diagram and costs the reader the gaps the arrows
are routed through, which was measured and was the wrong criterion.

### What the colours mean

The box of the **subject** - the current system on a system context view, the current component on a component
context view - is **gold** and outlined bold. A **relation** is drawn the way the architecture repository's
Confluence pages drew it:

| Relation | Arrow            |
|----------|------------------|
| Event    | dashed, green    |
| Command  | dashed, blue     |
| REST     | solid, blue      |

A message and a REST call differ by the line as well as the colour, so no meaning rests on colour alone. The
entity relationship diagram keeps its black crow's feet, which are data-model notation rather than relations.

**The colours are the same in either colour mode**, and that is a decision rather than an oversight. The site's
diagram plugin re-renders a diagram with the engine's dark palette when a reader switches, which moves
PlantUML's *own* fills and strokes - but never a colour written into the diagram's source. These two are
written into the source, because the subject is the subject and a relation is a relation in either mode.

The same holds for the boxes: above [`max-diagram-nodes`](configuration.md#the-architecture-model) other
systems, a diagram leaves the rest out and says how many. A system's own components are never left out of the
whitebox view - every one of them has a page, and one missing from it would be a page no diagram points at.

A component's context view is bounded the same way, by
[`max-context-components`](configuration.md#the-architecture-model) component boxes - its siblings and the
counterpart components of other systems together - and `max-diagram-nodes` other systems. The siblings are
drawn first and then one component of each other system in turn, so one large neighbour cannot push a
component's own siblings off its own page; a system whose components got no box is drawn as a single box, which
is what the whole view was before it named foreign components. And an entity relationship diagram is bounded by
[`max-schema-table-diagram`](configuration.md#the-architecture-model) tables: the tables something has a
foreign key into are kept first, so the arrows of the tables that are drawn still point at a box. A schema of
three hundred tables gives a reader a page that is useful rather than one that fails to render.

These bounds are on the picture and not on the facts. A diagram that had to leave something out says how much,
and the tables below it carry what it left out. **A folded picture is the one bound that changes how a picture
is drawn rather than how much of it there is**, and a dropped whitebox picture is the one that takes the picture
away whole rather than cutting it - a whitebox view is dense rather than long-tailed, so its first hundred
arrows are not a truthful part of it the way a schema's first hundred tables are. The list of tables below an
entity relationship diagram carries what it left out - up to
[`max-schema-table-list`](configuration.md#the-architecture-model) entries. That is a bound on the facts
themselves - with the bound on the entities of a configured group the only one - and [Tables of one name pattern are grouped, and the list is bounded](#tables-of-one-name-pattern-are-grouped-and-the-list-is-bounded)
is what it is for.

### Where the generated content comes from

The doc service **imports** the architecture model of each environment from its
[architecture repository](configuration.md#the-architecture-model), on a schedule of its own, and a build reads
what was imported. A generation run makes no call to the architecture repository at all, so a repository that
is being deployed cannot fail a documentation build - see [the import](architecture-import.md).

What a page shows is therefore the landscape as one import stored it, and every generated page says which
import that was, next to when the page itself was built. **The two are read together, out of one snapshot of the
database**, so a page never names an import its content did not come from - and an import that commits while a
build is reading can neither tear the landscape nor change it under the build. What the build generates from is
the model as it stood when the build started.

Note that the timestamp on a page is not the same thing as the staleness warning in the log. The page names the
import its content came from; the warning names how long ago the architecture repository was last read
successfully, which is what says whether the import is still working. A landscape nobody has changed for a
month is not stale - every import in between read it and wrote nothing.

An environment with no architecture repository is a legitimate configuration. Its tree carries the root page and
whatever was uploaded into it, and no build fails over it.

A site may say that it needs the model before it is published, with
`jeap.doc.sites.<site>.architecture-model-required` - the default. Such a site is **not published until its
model has been imported once**: the build is postponed rather than failed, so its request stays standing and
the next poll tries again. The only window this covers is the one between an instance starting and its first
import finishing.

### What a message page shows

A message type gets a page of its own under the building block view of the system that defines it: what it is,
its topic and scope, the contracts on it - and its **versions**, as a table with a row per version.

Where the [message schemas](architecture-import.md#the-message-schemas-looked-at-every-run-fetched-only-when-they-move) have
been replicated, a version's row splits into a sub-row for its key schema and one for its value schema. Each
carries the schema **folded**, then its name linked into the message type registry, and the value row says what
the version is compatible with. Folded, five versions take a screen and the contracts follow right below; the
schema a reader needs is one click away.

The schema is fenced as `java`, which it is not. What is stored is the architecture repository's **rendering** -
every `import idl` inlined, the base types dropped, the namespaces and the enclosing braces removed - and it is
deliberately not valid Avro IDL. There is no language that highlights it correctly, and Java is close enough to
read while being wrong enough that nobody mistakes it for the file; the link beside it is where the file is.

A version whose schemas were never replicated - a new one, or one a run missed at its deadline - keeps its row
in the table, which says so. A replication that is behind never costs a page.

The table is a `grouped-table` directive that `MarkdownWriter.groupedTable` writes and the site template builds
into a table, because a Markdown table can neither span rows nor hold a fold in a cell.

### What a component's pages show

A component already has a page in the tree of its system - its identity card, where a reader finds it in the
decomposition. Below that page it carries its own arc42 tree, with the four chapters the generator writes
into and any its team filled itself. **Which of the generated ones exist depends on what the architecture
repository knows about the component**: 1, 3 and 6 can always be written, and 5 appears when there is a
database schema, a REST API or a message contract to put in it. A component the architecture repository knows
only the name of gets three chapters and no empty folder - and a component it does not know at all gets one
page saying so, with whatever its team wrote beside it.

| Page                        | What it shows                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
|-----------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| *1. Introduction and Goals* | What the component is, its type, the team that owns it with their contact address, the system it belongs to, the importer that knows it, and when it was last seen with a warning once that is longer ago than 14 days - read live, see [below](#when-a-component-was-last-seen). It repeats the facts of the component's page in the system's tree deliberately: a reader who followed a link into the subtree should not have to go back out for the owner's name |
| *Component Context View*    | The diagram above, and the table of **every** relation with its counterpart, kind and label                                                                                                                                                                                                                                                                                                                                                                         |
| *Database Schema*           | The entity relationship diagram, the database name and schema version, and the list of every table with its columns, their types, whether they may be null and which keys they belong to                                                                                                                                                                                                                                                                            |
| *REST API*                  | The specification version, where the API is served, the count of operations, the **deep link into the Swagger UI of the architecture repository** - and a table per API group, with each operation's method, path and summary                                                                                                                                                                                                                                       |
| *Messages*                  | What the component produces and what it consumes, with the defining system, the topic and the versions under contract, each message **linked into the tree of the system that defines it** - which is not always the component's own                                                                                                                                                                                                                                |
| *Component Reactions*       | Written and empty on purpose: the reactions are observed at runtime and that import is not published yet, so the page says what it is waiting for                                                                                                                                                                                                                                                                                                                   |

**The REST API page is an overview and a link, not a rendered specification.** A rendered specification is a
second Swagger UI, badly, and there is a real one to link to. The groups come from the tags of the replicated
specification; the architecture repository keeps no tag of its own, so a component whose specification has not
been replicated gets its operations from the model instead, ungrouped, and the page says why. **The page is
written either way** - a component with endpoints and no replicated specification is exactly the case a reader
wants to see.

A tag the specification declares and no operation uses is not a group: it would be an empty table promising a
part of the API that is not there. An operation with several tags appears once, under the first.

**A message is documented once**, on the page of the system that defines it. A component's *Messages* page
links to it rather than repeating it.

**And the message need not be its own system's.** A contract is recorded on the message, so a component
consuming another system's event has that contract on nothing of its own system at all - which is the ordinary
case in a landscape that exchanges events. The page therefore resolves contracts across the whole imported
model, names the defining system in a column of its own, and links into that system's tree; where that is
another part of the site the link leaves this build's broken-link check and is rewritten to an absolute URL.
A component whose every contract is on other systems' messages gets the page all the same.

**A contract is matched on the system and the component, not on the component alone.** A component name is
unique within its system and nowhere else - two systems each having a `gateway` is ordinary - so the system is
part of the join. Where the model does not say which system a contract's component belongs to, the name is all
there is and is matched on its own.

**The REST API page describes the component's own operations and not the platform's.**
[`rest-api-excluded-paths`](configuration.md#the-architecture-model) leaves out what matches it, and its
default is the actuator - every jEAP service publishes the operational endpoints the platform needs, and on a
small service they outnumber the operations a reader came for. A group the exclusions empty is gone rather
than a heading over an empty table, the count in the facts row is what the page documents, and one line below
the facts names the operations it left out and why, so that the count can be compared with the specification.
It names twenty and counts the rest. It is no warning: leaving them out is intended. The exclusions apply to the
fallback list from the architecture model too: what a reader is not shown must not depend on whether the
specification has been replicated yet.

**The Database Schema page is written as soon as the model says the component has one**, replicated or not, for
the reason the REST API page is: between an architecture import and the replication of the schema there would
otherwise be no entry in the chapter at all, and no way to tell a schema that has not arrived yet from a
component that keeps no data. Until it arrives the page carries the schema version the model knows and says
that there is no diagram yet and that the next import brings one.

Two tables of a database schema are on neither the diagram nor the list: **`flyway_schema_history` and
`shedlock`**, matched ignoring case, are the machinery of a schema rather than the data of the component. The
page names the ones it left out, because a silently incomplete diagram is worse than one short sentence. The
two names are the jEAP conventions - the Flyway history table of `jeap-spring-boot-db-migration-starter` and
ShedLock's own - and they are matched **by name and not by role**: a component that renamed its Flyway history
table keeps it on the diagram, and one that owns a table of its own called `shedlock` does not get it
documented.

An artifact that cannot be read - bytes that are not JSON, a truncated document - costs its own page and
nothing else. The reason is logged with the component's name, and the page falls back to what the model knows.
There is no `try` around the generation of a site, so a malformed specification that threw would end the
documentation of every system of the environment.

#### Tables of one name pattern are grouped, and the list is bounded

**A partitioned table is documented once.** A component that partitions by day or by tenant publishes a table
per partition: one schema in the estate holds 6583 tables, of which 6321 are partitions of 260. Those are
grouped into one entry per table, named after the shared part of the name with a **`_*` postfix** -
`doc_meta_*` - and each such entry says how many tables it stands for and what their range is. Nothing is
dropped: the facts row keeps both numbers, as `6583 (260 documented entries)`, and a note on the page explains
the postfix.

**The page says what was observed rather than what it means.** The grouping reads a name pattern and compares
columns and primary keys, and a published schema says nothing about what a table is for - so the entry reads
*these tables share this name pattern and this shape*, not *these are partitions of one table*. Tables kept
deliberately apart, one per year or per version, look exactly alike to it, and the count and the range are what
let a reader check.

A family is recognised by two signals, and the second is what makes the first safe:

| signal | what it is |
| ------ | ----------- |
| the stem | the name without its last segment, where that segment looks like a partition key - `_202609`, `_20260904`, `_54`, `_ym110` |
| the column signature | the ordered columns with their types and nullability, and the primary key. Shards of one table are identical, because the database generated them from one definition. The **foreign keys are deliberately not compared**: a hand-sharded child table often carries a reference per shard. The entry that stands for the family shows the keys **every** shard declares - a key into the counterpart shard of a parent is the same key in each, because both shards are one entry - and says how many keys only some of its shards declare |

**Two tables of one stem make a family**, so a table partitioned by month is grouped from its second month on.
Two tables kept apart on purpose with identical columns, such as `audit_2024` and `audit_2025`, are grouped too,
and the count and the range on the entry are what tell the reader. A stem whose tables do not all share their
columns and their primary key is left alone entirely. That is deliberate: an `order_v1` beside an `order_v2` whose columns differ are two tables,
and a reader shown one row would never learn it. Nothing here infers what a table is *for* - PostgreSQL knows
the answer properly in `pg_inherits`, and the day the schema publisher passes it on this heuristic goes away.

**An instance can also group tables by configuration.** A component may keep one table per entity and month -
`id_orders_2611`, `id_parties_2611` - so that thousands of tables share one structure under hundreds of names.
The name heuristic above groups each entity's months, but it cannot see that the entities are alike.
[`jeap.doc.generator.schema-table-groups`](configuration.md#the-architecture-model) names such tables per
component with a regular expression. Its named group `entity` says which entity a table belongs to, and its
optional named group `partition` gives each entity its range. A configured group works like this:

- It is applied **first**, and the name heuristic groups whatever is left.
- **The shape is still a prerequisite.** Of the tables a pattern matches, only those with the most common
  columns and primary key are grouped. The matching tables of another shape are documented apart from the group,
  like any other table: on their own, or as one entry where they are partitions of one table. The group's entry
  says how many such tables there are. A single table is never a group.
- A table belongs to the first group of its component that matches it. A match in which `entity` is empty or
  absent is no match.
- The entry is headed by the group's configured name. It shows the shared columns once, then one row per entity
  with its number of tables and their range. The entities are bounded by
  [`max-schema-group-members`](configuration.md#the-architecture-model) (**1000**), and the entry says how many
  it did not list.
- A foreign key into any grouped table points at the group's box on the diagram, and the Key column of the list
  names the group. A key into a partition names its family the same way, also between groups: a partitioned group
  whose tables point at their counterparts in another group draws one arrow between the two. A name the schema
  does not list, such as a partition dropped since, still finds its group or family by its name.
- The entry shows only the foreign keys **every** table of the group declares: the same columns, pointing at
  tables that are documented as the same entry. The entities of a group can point at different tables, so a key
  only some of them declare is left out, and the entry says how many it left out.
- A note says that the grouping is configured, so it is not read as something observed in the names. The pattern
  itself is not on the page.

A changed group takes effect the next time the part of that component's system is built, like every other
setting that is applied when a page is written.

**Grouping happens before either bound applies**, which is what turns both bounds into a formality for all but
two schemas in the estate. Then:

- the **list** writes the first `max-schema-table-list` entries (**200**) by name, with their columns,
- the **diagram** draws `max-schema-table-diagram` of *those* (**100**) by priority - out of the listed
  entries, so a box on the diagram always has a list entry to look it up in, and the diagram is bounded by
  the smaller of the two limits.

Each bound says so on the page, and each says only what it did: the diagram's note counts against the entries
the page **lists**, because the diagram draws out of those - a page whose list is bounded shows fewer boxes
without the diagram's own bound being anywhere near, and the note that named the renderer for that would name
the wrong cause. Where the diagram drew every listed entry there is no diagram note at all, and the list note
carries the rest.

`max-schema-table-list` is a bound on the facts rather than on a picture - with `max-schema-group-members` the
only one - and it is what makes a schema page's cost finite: unbounded, one component's page carried 33 527 rows of columns and cost an hour and a half
to build. Where it applies the page says how many entries it did not write, and it **links nothing**: the only
other place that carries every entry is the architecture repository's own API, which is not a page a reader of
a published site can open. In the measured estate two components' pages are shortened, by about 60 and 54
entries - and after grouping, those entries share a name pattern with tables that are already on the page.

### The live excerpts on a system's and a component's page

A system's page and a component's page show what of the system is deployed where, and how it scores in
governance - read **live**, in the reader's browser, rather than written into the page. Deployments happen many
times a working day, a scoring run changes the scores up to four times a weekday, and a page carrying either
would have to be generated again for each - or would go stale the moment it was not.

So the generator writes a placeholder, below the facts and before *Documentation*, in every environment tree.
On a system's page the facts end with **its components**: a table of every component the tree's model holds,
sorted by name, with its type and description, each linking to its page on this site. That table is written
whether or not there is an excerpt, and it is how a reader stays on the site - the names in an excerpt lead to
the site the excerpt comes from. The template that writes a component's page says where it is
(`StructureTemplate.componentPage`), so the root page names no template's paths. The placeholder:

````markdown
```jeap-excerpts
{"page": "system", "system": "orders", "environment": "prod", "components": ["orders-intake", "orders-payment"]}
```
````

It names what the architecture model of the tree holds and nothing else - the system, and on a system page its
components sorted by name, on a component page that one component - so a scoring run changes no part's content
hash. The site template hands the block to its excerpts component, which reads two excerpts once the page has
mounted, each with one request and each on its own: the deployment excerpt first, from
[`GET /ui-api/excerpts/deployments?component={component}…`](api.md#the-deployment-excerpt) with every component
of the placeholder, then the governance excerpt, from
[`GET /ui-api/excerpts/governance/systems?system={system}`](api.md#the-governance-excerpt).

The deployment excerpt:

- **Columns** are the environments of this site, in their configured order and with their labels. A
  deployment-log environment is the site environment of the same name ignoring case - `PROD` is `prod` -
  and one the site does not have gets no column. The environment of the page's tree is tinted, and its header
  says *current environment* to a screen reader. A site without environments shows no deployment excerpt.
- **System page**: a row per component of the placeholder the answer knows, sorted by name, linking to its
  version flow on the deployment site; a cell per environment with the current version, linking to its
  deployment's details. A version of the form `x.y.z-yyyyMMddHHmmss` shows `x.y.z` and below it the day it
  was built and the day it was deployed; any other is shown whole with the day it was deployed; the whole
  version is the tooltip. A version that differs from the one on the site's main environment is marked
  `≠ <main>`, never in the main column and never where the component has no version there. `–` where it
  has none. Below the table the system's last deployment, and at the bottom a link to each system of the
  deployment log the components belong to.
- **Component page**: a row per environment with the current version, when it was deployed and that
  deployment's state, then its five latest deployments with start, environment, version and state.
- **States** are ✅ success, ❌ failed, ⚪ cancelled and ⏳ running; any other is its name in lower case.

The governance excerpt:

- **System page**: the system's score with its marker, trend and the last 14 days as a line, the time of the
  scoring run, and a row per component of the placeholder - the lowest score first - with its score and the
  rules it fails, each linking to its page on the governance site.
- **Component page**: the component's score, and the rules it fails with the state, the comment - its first
  line and first detail, cut at 200 characters, and how many further details there are - and since when;
  below it how many further rules it complies with, and how many are paused or disabled.

Either excerpt shows **nothing at all** until its answer arrives, and on a `204`, any other status or error, or
after five seconds: no frame, no spinner, no message. An instance without a deployment site or without a
governance site, a component that was never deployed and a system that is not scored show the page as it was,
less that excerpt. A component is found by its name, else by the name that differs in case only; one the
answer does not know gets no row. A deployment excerpt with no row at all is not shown; a governance excerpt
with no row still shows the system's score.

Times are shown in the offset the service answered with, not converted to the browser's time zone, so that they
read like the rest of the generated page. The excerpts need JavaScript and are not in the site search: they are
not in the published HTML the index is built from, and they carry `data-pagefind-ignore` should that change.

### When a component was last seen

A component's page shows when an importer of the architecture repository last saw the component, and warns
*Not seen recently* once that is more than 14 days ago. Both are read **live**, on the component's page in the
system's tree and in chapter 1 of its own tree. An importer upstream moves that time whenever it sees the
component again. Written into the page, it would change every component page of the landscape with every
import, and every system would be generated again for a value nobody documented. A stale warning written at
generation would also never appear on a page that is not generated again.

So the generator writes a placeholder below the facts table, which names nothing but the model's names:

````markdown
```jeap-last-seen
{"system": "orders", "environment": "prod", "component": "orders-intake"}
```
````

The site template hands the block to its last-seen component. It reads
[`GET /ui-api/architecture/component-sightings?environment={environment}&system={system}`](api.md#when-the-components-were-last-seen),
one resource per system, so the component pages of a system share one cache entry. The time is shown as the
service wrote it, in the time zone of the service. Whether it is stale is decided by the service when it
answers. The line shows **nothing at all** where the component was never seen, the answer does not name it, the
service answers `204`, or the fetch fails or takes too long. Like the excerpts, it needs JavaScript, is not in
the site search, and carries `data-pagefind-ignore`.

### The blocks of the deployment site

The [deployment site](deployment-site.md) carries three blocks that the site template's code block hands to a
component of its own (`src/theme/CodeBlock`). The pages stay plain Markdown, and the search skips the blocks
as it skips every fence.

**`jeap-deployment-details`** is the one block of the details page, with `{}` as its body. Its component takes the
deployment's identifier from the page address and reads the details live, from
[`GET /ui-api/deployment-log/deployments`](api.md#the-details-of-a-deployment). It writes times in the zone the
generator names as `displayTimeZone` in `site.json`, which is the zone of the lists.

**`jeap-deployment-stage`** is the list of a stage page, with the environment and the period of the list as its
body: `{"environment":"PROD","period":"week"}`. The period is worded as in the paragraph above the list, and both
values are fixed by the configuration, so the block moves with no deployment. Its component reads the list live,
from [`GET /ui-api/deployment-log/stages`](api.md#the-deployments-of-a-stage), and writes it with the columns of a
generated list and in the same zone as the details page. It names the period where it says what the list leaves
out, as the generated lists did. It gives the table the sort and filter controls of a
generated one once its rows are in. A block that names no environment shows nothing.

**`jeap-version-flow`** is the data of a component's diagram, above its versions:

````markdown
```jeap-version-flow
{"stages":["REF","ABN","PROD"],"versions":[{"name":"1.2.0","deployments":[["d-17","REF","2026-10-20T09:33:00Z","SUCCESS"]]}]}
```
````

- `stages`: the stages in staging order. These run from the first stage of the version flows to the last, and
  include any other stage a listed deployment ran on. Where the Deployment Log Service does not name an end,
  the range runs to the first or last environment.
- `versions`: the versions in the order the page lists them, each with its listed deployments. A deployment is
  `[external ID, stage, start, state]`, positional, because the block is the largest part of a component page.
  The block holds only what the page lists. A deployment without a start time is in the table but not in the diagram.

The component draws the stages side by side and time from the bottom up, one row per moment a deployment
started. Each version is one line through its deployments in the order they started, in one of eight colors in
turn. When two versions are on one stage at the same time, each gets a lane of its own. Each point marks the state:
✓ success, ✕ failure, − cancelled, ◷ started. A point links to the deployment's details, and its tooltip
names the version, stage, time and state. A block the component cannot read draws nothing.

### What the navigation shows

**The sidebar shows the path to the open page.** Only the structure at the top of a system's sidebar starts
open. Every category below it starts closed, Docusaurus opens the ones on the path to the page the reader is on,
and opening a category closes its siblings (`autoCollapseCategories`). The open page has the accent background,
whether it is a page or a category with a page of its own; the categories above it keep only the colour.

**The root page's sidebar lists the systems.** Each of them is built as a part of its own, so their pages are
in no tree the shell's build can see: the generator names them in `environments.json` and the site template
hangs one link per system under the systems index. The category is found by a custom property in its
`_category_.json` rather than by its label.

**A deployment site's sidebar crosses its parts too.** Its shell writes the Systems and Changes categories with
the link to every system's and every Jira project's part in `customProps.partLinks` of their `_category_.json`,
and the template lists them after the category's own pages. A system's or a Jira project's part shows its own
pages, and above them the fixed links the content names in `site.json` as `partWayOut`: the start page, the
systems, the stages and the changes. The same links for every part, so that they move no part's digest.

**A site without diagrams is built without the diagram plugins.** Where the content writes
`diagramPlugins: false` into `site.json`, as the deployment site does, the template registers neither PlantUML,
nor Mermaid, nor the reaction views, and saves their share of the fixed cost of every build. The components the
template draws itself stay.

**A link into another part stays in the reader's tab.** Such a link is rewritten to `pathname://` so that it
escapes the build's broken-link check, and Docusaurus reads any protocol as "not this site" - which made every
one of them open a new tab. The template passes `target="_self"` for those hrefs, in
`src/theme/MDXComponents/A` for a Markdown link, in `src/theme/DocSidebarItem/Link` for a part's way out, and
in the configuration for the footer and the navbar logo. Links inside a diagram were never affected: they are
written absolute and rendered by PlantUML, which navigates the top-level context.

**An instance of several sites links them in the header bar.** The generator writes the instance's title and
one tab per site - label, URL, whether it is the current one - into `site.json`, and the template renders the
tabs left in the bar as plain links: every site is its own Docusaurus build, so a tab is not a route of the build
it sits in. The generator writes them only for an instance with more than one site or a configured title, so a
single site keeps the content it hashed to. On an instance of several sites, a change to the sites changes the
content of every part once, and each part takes it with its next build - see
[Configuration](configuration.md#several-sites-in-one-header-bar).

### Every table can be sorted, and a long one filtered

**A reader sorts any table by a click on its header**: ascending, descending, then back to the order the page
wrote. A column of numbers alone - `12'408`, `987`, `1.10` - is right-aligned and compared by value, so `987`
comes before `2'150` and `1.9` before `1.10`. **A table of more than 15 rows also gets a filter** above it: a row
stays when it contains every word typed, the matches are marked, and the bar counts the rows left. Escape
or the clear button shows every row again.

It is `src/clientModules/tableControls.js` in the site template, and it applies to generated and uploaded pages
alike - nothing on a page asks for it. It moves the rows and cells a table already has and builds no cell from
text, so links, code and escaping stay as they were. **A table with a merged cell is left alone**, such as the
versions of a message page: sorting its rows one by one would tear a sub-row from its version.

**A table never runs over what is beside it.** Every table of a page is in a box of its own, which scrolls
sideways where the table is wider than the article (`src/theme/MDXComponents`), and the table is as wide as the
box. Code in a cell may break anywhere: a URL or a version in code is one word as long as itself, and would
otherwise set the least width of its column. So a table of endpoints wraps its URLs and fits; one with more
columns than the article has room for scrolls. The filter bar stays above the box.

### The contents of a page slide in from the right

**The article always has the whole width, and its text a reading width.** Paragraphs, lists, quotes, headings and
admonitions are at most about 80 characters wide; tables, diagrams, code and embedded components take the whole
width, which is what it is for. A page with headings offers its contents through a slim vertical tab at the right
edge, below the navigation bar, labelled *On this page*; the article keeps a gutter for it, so the tab covers
nothing. It opens a panel over the content with the page's headings, the one in view highlighted. The panel closes
on Escape, on a click outside it, on its close button and when a heading is chosen, and the keyboard then goes to
that heading. The contents need JavaScript: without it, the page reads as written, without them. A column of
contents beside the article took a quarter of its width on every page, and a wide table ran into it. A page whose
front matter says `hide_table_of_contents: true` offers no contents, and an uploaded page may say so too - see
[custom documentation](custom-documentation.md).

### Who is on the other side, on a component's pages

A component's **REST API** page names, per operation, the components known to call it - the **Callers**
column - and its **Messages** page names the **Consumers** of what it produces and the **Publishers** of what
it consumes. Both were on the architecture repository's Confluence pages and are what a reader asked back.

| Column                   | Read from                                                                            |
|--------------------------|--------------------------------------------------------------------------------------|
| `Callers`                | the REST relations of the landscape whose provider is this component                 |
| `Consumers`, `Publishers` | the contracts of the message itself, so this page and the message's page agree       |

**A caller is joined to an operation by its method and its path.** The operation comes from the replicated
OpenAPI specification while the relation carries the path of the architecture repository's `RestApi`, and the
two spell one path differently. The path is normalised the way the architecture repository normalises it
itself - `RestApi.pathWithoutVariableNames`, which is how its own importers resolve an observed call onto an
operation: every path variable becomes `{}`, so `{bpId}` and `{businessPartnerId}` are one segment, and one
trailing slash is removed unless the path is `/` itself. The method is compared ignoring case, because here
the two sides come from two different parsers.

**A called operation the specification does not declare keeps its callers.** The model holds concrete paths -
a `GET /api/vats/1` against a specification with no `/api/vats` in it - that no normalisation joins onto a
row. They are named under the tables, with their callers, rather than dropped.

**A Pact contract rides with the caller that has one**, as a small `pact` link raised above the line after the
name - it is on the relation, and the doc service has imported it all along without showing it. The page
writes a `:sup[…]` directive rather than a `<sup>` element, which `remark-superscript` in the site template
turns into one: raw HTML in a page is escaped and shown as text. A counterpart is a link where this
run wrote the component's page and plain code where it did not, and an operation or a message with no
counterpart gets `-`.

**A list inside a table cell is a `:list[:item[…]]` directive**, which `remark-cell-list` in the site template
turns into `ul` and `li` - a Markdown list cannot stand in a cell, and raw HTML is escaped. The governance pages
use it for the further lines of a rule's result.

**The view exclusions do not reach these columns.** `view-excluded-components` and `view-excluded-relations`
bound the views and the relations tables written from them; a counterpart is read from the relations and the
contracts themselves, so an excluded component is named here like any other - `POST /api/dbschemas` keeps all
its callers on the page of the component that offers it.

The cell holds every counterpart, comma separated. **The site template shows the first three and puts the rest
behind a `+N more` chip** the reader opens - `tableControls.js` again, the module that sorts and filters, so
the page itself is complete for the filter and for the search index. Filtering for a name the chip hides opens
that cell, and clearing the filter closes it again.

### The page that describes the documentation

Every environment tree, and the one tree of a site without environments, carries an **About This
Documentation** page, at `/about-this-documentation/`, linked
from the root page and from the footer. It answers what a reader of a published site cannot otherwise find out:
what they are looking at, where it came from, and when it changes next.

| Section                         | What it says                                                                                                                                             | Where it comes from                                   |
|---------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------|
| Overview                        | The site, the tree, the structure templates this instance generates, whether an upload publishes the site, whether it waits for the architecture model   | The configuration, through `DocumentationProvenance`  |
| The publication you are reading | Which build produced this site and when - and the numbers of that run, fetched                                                                           | The build itself, and `about-this-documentation.json` |
| The environments of this site   | Per environment: which tree it is, what its model contributed, when that content was imported. Left out on a site without environments                   | The run                                               |
| Scheduling                      | A row per scheduled job of the service - the import that publishes the site, the reconcile, and the three clean-ups - and, fetched, when each fires next | The configuration, and the live status                |

**One page per tree rather than one per site**, which is forced rather than chosen: the site template switches
Docusaurus' pages plugin off, so a page outside the environment trees cannot be served - and a single page in
the main tree would be linked from the others as `/about-this-documentation/`, which the environment-links
plugin prefixes with the reader's tree, giving a route nothing wrote and a build that fails on a broken link.

#### The numbers of the run, and why they are fetched

A page cannot describe the build that writes it. The pages, the bytes and the duration are known when the
generator has finished; the page was written at the start of the same run. Printing the previous
publication's numbers instead would print numbers that are not the reader's.

So the run writes them **at the seam** - after the generator, before the upload, while the site is still on
local disk:

```text
generate()                                 the content, the template, Docusaurus
  └─ pageCount, sizeInBytes, generatorMillis         ◀ the numbers exist here
describeRun(...)  ──▶  about-this-documentation.json  ◀ written into the output
publish(prefix, directory)                            the upload
```

The page links that file absolutely and a client module of the site template fetches it, takes **only its
path** so the request is same-origin whatever `jeap.doc.publication.url` says, and fills a table in after the
heading. Everything about it degrades quietly: a reader with no scripts, an older publication without the file
and a fetch that fails all get the page as written, which is why the sentence under that heading names the file
rather than relying on the table appearing.

#### What is true only now, and why it is fetched too

The same problem one step further along. A part whose documentation has not moved is not generated again - that
is what the content hash is for - so its pages keep the words the last build wrote. For provenance that is the
truthful reading. For **status** it is a lie that nobody can correct, and the sharpest case is the one that
matters most: an import that stops running would leave the page claiming *last read 09:45* for as long as
nobody changed a document, because the page that would report the failure is the page that stopped being
rebuilt.

So the `Next` cell of every row of the schedule table is not written into the page at all, and is fetched.

`GET /ui-api/sites/{site}/live-status` answers the whole site in one request - every schedule the page
tabulates, and every environment's last read for whoever reads the resource itself. It is in the API the pages
read in the browser, which is open and read-only, and is therefore served to anyone who can read the site,
exactly as the page is; the administration API below `/api` is a different resource with a different rule, and
what may be published is decided in `DocumentationProvenance` for both. It is answered `no-store`: a cached copy would be the frozen page again
with an extra step.

The page keeps its cells and links the resource under the table as its source. The client module finds the
resource through that link, uses only its path, and inserts nothing when the fetch fails - the same three
choices as the numbers of the run above.

### Search is the last step of a pass

A pass ends by indexing the sites it published a part of - one index over the whole site, built from the same
content the parts are written from, once per publication whatever the number of parts and whichever instance
published them. There is no schedule: a site is indexed when it changes, and at most once per
`jeap.doc.search.min-interval` (30 minutes) - an index that comes sooner is deferred, and whichever instance
looks next once the interval is over builds it, after any pass, an idle one included. Indexing runs after the parts are
published and **cannot fail a publication**: a site whose index could not be built goes on being searched with
the index it had before.

**[Searching the documentation](search.md)** is the whole of it - what is indexed, what a reader gets, where an
index lives and how one is cleaned up.

### And there is no sitemap

For the same reason, one step further along. The sitemap plugin writes `sitemap.xml` at the root of the build
that ran, so a site published as several builds emitted one sitemap per part - and only the shell's is at a
path anything requests, naming the environment root pages, the systems index and the about pages, and none of
the documentation. A sitemap that claims to be the site's and lists none of its content is worse than none.

What would be right is a **sitemap index** the shell writes from what the other parts emitted. That is the
doc service's to write rather than the generator's, like the search, and it is not worth the machinery for a
crawler hint on documentation nobody crawls.

### The runtime views

Chapter 6 is written from what actually happened rather than from what the model says: the reaction graphs the
[reaction observer](architecture-import.md) of that environment saw, imported beside the architecture model.

| Where                                             | What it draws                                                                                                  |
|---------------------------------------------------|----------------------------------------------------------------------------------------------------------------|
| A system's `runtime-view/system-reactions/`       | Which message makes one of the system's components react, and what it publishes in answer                      |
| A component's `runtime-view/component-reactions/` | The same for one component, linked from its group menu on other pages |
| A message's own page, in chapter 5                | A `## Reactions` section: what was observed reacting to that message, one diagram per variant                  |

**No reactions, no chapter.** A system, component or message nothing has been observed reacting to gets no
page at all, and the landing page does not link one - an empty page would say *this system does not react*,
which is not what an absence means. It is also the normal state of a platform whose reaction observer has just
been switched on.

**The diagram is the browser reaction viewer**, deriving its selection from the complete environment
snapshot. The old generated DOT diagram is no longer emitted. Group and interface context menus link to
component and message documentation; targeting a particular node or variant through a deep link is not yet
supported by this viewer.

`FULL_REACTIONS` supplies chapter availability, message variants, reaction tables, documentation links and
the viewer. Each service instance holds the parsed snapshot per environment, keyed on the stored graph's
import timestamp, checked through a projection without graph bytes. Parallel parts share the snapshot
and documentation index. A graph replacement reloads the bytes; an architecture model change rebuilds
ownership and documentation links. An unchanged graph confirmation does not reload the bytes.
The browser snapshot hash covers content and ownership, excluding the import timestamp. An identical
graph imported again therefore leaves the shell and unpartitioned-site content digests unchanged,
while graph or ownership changes still invalidate them. The JSON retains the import timestamp as provenance.
Within a part the same snapshot supplies its JSON and pages. Component ownership includes the system, so equally named components in different systems stay
separate. Unknown ownership is retained in message views without inventing component destinations. The
three subject import kinds and their indexes are retired.

**And a table sits under every graph** with one row per reaction - what triggered it, which component reacted,
what it published in answer and how often it was seen. Its text is searchable with the browser's own
find-in-page. A generated table of the initial selection remains available if the graph cannot be drawn.

The last column is **Median per day**, the reaction's daily median within the observer's statistics window.
Decimal values and zero are preserved; a missing median fails snapshot validation. The live table describes
the individually visible reactions, including HTTP operations and unknown interface types. Superseded
reactions stay in the snapshot and start behind a hidden-content hint. Explicitly revealed reactions also
appear in the live table.
The browser derives live rows from the same JSON and state as the graph, so collapsing or expanding a group
updates its rows too. Filtering and sorting affect only the table and persist across graph changes.

The message pages are the one runtime view that is not in the runtime chapter. A message is a building block
of the system that defines it, so its page is in chapter 5, and a reader who has the message in front of them
should not have to go to chapter 6 to see what answers it. That section names its own source and its own age,
because the page's front matter names the model.

## What makes a build happen

Everything that wants documentation rebuilt asks for a **part** of a site, and none of them builds:

|                             | Which part                                                                                                                                                                                                                                                                                                                                                                                                                          |
|-----------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **An upload**               | The part that carries the system the documents are for, and the shell. An upload names a system and no environment at all, and with a part per system it does not have to. The shell holds the systems index, which changes when a system is documented for the first time. A removal asks the same way; once the site no longer has the system, only the shell is asked for. A static site's tree asks for its one part            |
| **The architecture import** | After a scheduled round, the shell and the parts of the systems the round changed, of every site whose content is the documentation of the systems and that documents an environment it changed - and **every part** where a step names the whole environment, and once a day. After an import somebody asked for, and after the catch-up at startup, every part - see below. `jeap.doc.build.triggered` is how many parts that was |
| **Another import**          | The shell of a governance site, after the governance import. The parts of a deployment site: after a webhook call the shell and the parts of the systems and Jira projects it named, after the hourly and the full import every part - see [the governance import](governance-import.md) and [the deployment site](deployment-site.md#when-it-is-generated)                                                                         |
| **An operator**             | The part they named, or every part of the site - `POST /api/sites/{site}/builds`, see [API](api.md). It ignores `publish-on-upload`: a site published only when something is uploaded to it is exactly the site somebody has to be able to publish by hand                                                                                                                                                                          |

All of them leave the same thing behind: a **request** for that part, at most one at a time. Everything else
follows from that.

A trigger also asks its own instance to look **now** rather than at its next poll, because that instance
already knows there is work - see [the pass](#how-an-instance-builds-a-pass). The other instances find out
when they poll.

**A trigger that asks for every part names a publication**, and every one of those requests carries its
identifier. That is what makes the wall clock of a full publication measurable: its parts are built across the
instances, so no single one of them knows when the last of them finished - see
[Observability](observability.md#the-publication-start-to-finish). An upload names no publication: it asks for
one system, and that is not a publication.

### The import is what publishes a site

There is no publication schedule. The architecture import runs hourly at a quarter to, one round over every
environment, and when the round stored something it asks once for the documentation it changed - so the sites
are published hourly, from a landscape that is minutes old, on one schedule rather than two that could
disagree.

**What a round asks for is what moved.** Each step names the systems whose documentation it changed: the model
step those whose documentation differs from the stored landscape and their neighbors, an artifact step the
systems of what it stored or removed. Per site, that is the shell and the parts of those systems - no
publication, the way an upload is none. Where a step names the whole environment - the first import, a stored
landscape that cannot be read, the reactions - every part is asked for, as a publication. See
[the architecture import](architecture-import.md#what-a-round-asks-to-be-built).

**Once a day per environment, every part.** The first round in which an instance imports an environment, after the
day changed or after the instance started, asks for every part of every site documenting it, whether or not
anything moved. That is also what brings a new release's templates to the parts no change asks for, within the
first round after a deployment. A part whose content has not moved is not generated: the build writes the content,
hashes it, finds the hash it already published and stops there. So the safety net costs the content of every part -
two seconds for a landscape of 19,000 pages, measured - and never a site rebuilt. An import somebody asked for, and
the catch-up at startup, ask for every part too.

A run that finds the landscape it already had asks for nothing at all: the whole landscape is compared by one
hash before anything is written, and an unchanged one is not even stored. A run in which only the time
components were last seen moved stores the landscape and asks for nothing either: the pages read that time
live - see [when a component was last seen](#when-a-component-was-last-seen). So an hour in which nothing
documented changed costs one HTTP conversation with the architecture repository and no build.

**A site no import publishes is reconciled on a schedule of its own.** A site whose environments have no
architecture repository behind them is asked for by no import, so its only other triggers are an upload and an
operator - and because the content digest covers the site template and what the generator writes, it would keep
serving what an earlier release generated. `jeap.doc.build.reconcile-cron` asks for every part of exactly those
sites, every four hours through the working day by default, and `-` switches it off. It is nearly free: a part
whose content has not moved is not generated. Those builds carry the trigger `SCHEDULE`.

**Every step that stored something asks.** The OpenAPI specifications, the database schemas and the message
schemas are replicated by steps of their own, and a component that publishes a new specification while its
architecture model stays the same gets the rewritten page after the same round.

The landscape is stored either way: asking for the documentation happens after the import has written it, so a
trigger that fails never costs the landscape. What it would have asked for waits for the next round that
changes those systems, or for the next ask for every part, a day at most.

A site no architecture repository feeds is published when something is uploaded to it, and by an operator.

### Several triggers are one build

A request that is already pending is left exactly as it is, and the request is taken - cleared - at the *start*
of a build, before anything is read. So every trigger arriving while a build runs finds the flag clear and sets
it again, and **the next run serves all of them at once**. Three uploads for one system during a running build
produce exactly one further build, not three.

And a build that is asked for twice over is cheap the second time: the content is written, hashed, found to be
what is already published, and the site generator is never started. That is a `SKIPPED` row, and the number of
them is the meter that says the split is doing what it is for.

### One build of a part at a time

A build holds a lock named after its part, so two instances never build the same part at once - and two
*different* parts are built in parallel, because a system that takes a minute must not hold up one that takes
ten seconds.

An instance that dies mid-build holds its lock until the lease expires. The next build of that part marks what
it left as `ABANDONED`, which is what turns a row that would otherwise say `RUNNING` for ever into a fact.

### How an instance builds: a pass

An instance does not build one part per poll. It builds in a **pass**: it fills its
`jeap.doc.build.max-concurrent-parts` slots from what is owed, and **refills the slot of a part that is done at
once**, until nothing is left that it can build.

That is not a detail of the implementation, it is most of what a full publication costs. Before it, a poll took
the first three parts, waited for the slowest of them, and returned - so the other slots stood empty for the
tail of every batch, and then the poll interval passed with nothing running at all. On a landscape of fifty
parts that was about half the wall clock.

Six things about a pass:

- **What is owed is read again after every build.** A pass over a whole landscape lasts minutes - one on
  ApplicationPlatform dev lasted an hour and 58 minutes - and an upload arriving in the middle of one is
  served by that pass rather than by the next. **That holds for a part the pass has already built**: it is
  offered again, and built again, when a request arrives after the pass last offered it.
- **A part is otherwise offered once per pass.** Held by another instance, or a build that threw where nothing
  should - neither is looked at again until the next pass. Going back to another instance's part is the spin
  the rule exists to prevent, and re-running a build that threw inside the same pass is a retry loop.

  It cannot spin, and that is a property of the data rather than of a guard: a request keeps the instant it
  was first asked with, so a burst of triggers during one build is one row and one re-offer - and the
  re-offered build claims that row. The next re-offer needs a request written after *that* claim.
- **The order is each instance's own, within a second of request time.** Every instance reads the same pending
  requests, and a full publication writes all of them with one instant, so a shared order would put every
  instance on the same part and all but one would lose its lock. Between seconds it is the oldest first, so an
  upload cannot be overtaken for ever by a landscape that is imported every hour.
- **The largest parts go first.** A pass ends when its last build ends, so a part of five thousand pages that
  starts last adds the whole of itself to the wall clock. Size is the pages the part was published with - a
  build is about thirty milliseconds a page - banded coarsely so that parts of a similar size stay
  interchangeable and the point above still holds. A part that has never been published counts as the largest
  there is.
- **The shell of a site goes after its other parts** asked for in the same second. It carries the links into
  them and answers every path no published part claims, so published first it would link to parts that are not
  there yet. A shell asked for earlier still goes first: age beats this rule, as it beats size.
- **A request that a webhook call led to goes first.** It is ranked as if it had been asked for two hours before
  the call, so a deployment reported during a full publication is built before the remaining parts of the
  publication, and before an upload of the last two hours. A call that joins a pending request ranks it by the
  call, never later than its own age. Three things follow from the rules above:
  - **The lead ends.** A request without a call that has waited longer than two hours keeps its place, so a
    steady stream of deployments cannot hold up an upload for ever.
  - **The webhook's own parts and its shell share the call's second**, so the shell still goes after them. It goes
    before the rest of the publication, which is what shows the deployment on the start page and the stages
    soon. The rest is served from its earlier publication meanwhile. The exception is a part of the site that
    has never been published, whatever led to its request: the shell does not go before it, because nothing
    would serve that part's pages once the new shell replaced the old one. The shell is ranked at the second of
    the last such part instead, so it keeps what is left of its lead. That is what the first publication in
    parts after a whole-site one looks like, and the first deployment of a new system.
  - **It goes ahead of a part that waits for slots.** A site that weighs several
    [build slots](configuration.md#one-build-of-a-part-at-a-time-and-a-sites-weight-in-build-slots) waits at the
    head until enough are free, and nothing behind it overtakes it. The order is read again for every slot, so a
    webhook request that arrives meanwhile is ahead of it, not behind it - for as long as the lead lasts.

**`max-concurrent-parts` is a memory decision rather than a parallelism one**: every concurrent build holds a
Docusaurus run in the same container, and the memory of a build is what decides whether it survives at all. It
is worth raising only against the memory a build is measured to hold, and not past the cores the container has.
At `1` there is no thread pool at all and the parts are built one after another, still within one pass.

**What the poll interval decides is how soon an idle instance notices work**, and nothing else: a pass drains
what is owed by itself. Whether the slots were used is
[`jeap.doc.build.slots.busy` against `jeap.doc.build.slots`](observability.md#the-slots-and-whether-they-were-used),
and a pass says so in one line when it is over.

Passes run on a thread of the instance's own rather than on the task scheduler, which one build of several
minutes would otherwise hold - and with it the architecture import and the nightly clean-up.

## What a build leaves behind

Every run is a row in `documentation_build`, and it is what to read first:

| Column                        |                                                                                                                                   |
|-------------------------------|-----------------------------------------------------------------------------------------------------------------------------------|
| `part`                        | Which part of the site this build produced - `shell`, or `system-<slug>`                                                          |
| `state`                       | `RUNNING`, `SUCCEEDED`, `FAILED`, `ABANDONED`, `ABORTED` or `SKIPPED` - the last of these being a build that had nothing to publish |
| `trigger_kind`                | `UPLOAD`, `IMPORT`, `SCHEDULE`, `MANUAL` or `RECOVERY` - why this run happened                                                               |
| `started_at`, `finished_at`   | when, and for how long                                                                                                            |
| `instance`                    | which instance ran it, for a log search                                                                                           |
| `object_prefix`               | where its output lies                                                                                                             |
| `page_count`, `size_in_bytes` | what it produced                                                                                                                  |
| `docusaurus_millis`           | how much of the run was the site generator itself - the number that says whether a slow build is the generator or the doc service |
| `failure_reason`              | what went wrong, with the last lines of the generator's output when that is what went wrong                                       |
| `content_digest`              | what the content it published hashed to. The next build of that part compares its own content with this, and publishes nothing if they agree - unless the request that led to it was **forced**, which is what an operator asking for a build by hand sets |

**What is published for a part is its newest `SUCCEEDED` row, by id.** The transaction that records a success
also writes that build to `documentation_published_part`, one row per part with the columns serving reads. That
write is skipped if a newer build of the part is already published, which happens when a build whose lease was
lost succeeds late. Serving reads one row per part, however long the history is. A site is therefore published
when its shell part is, and a page of it is served out of the publication of the part that owns that page.

Old rows are removed nightly, after `jeap.doc.build.history-retention` - a fortnight by default, because a
part per system writes a row per part per import - **except the published one of each part**, which is kept
whatever its age. A part that is only ever built when something is uploaded to it would
otherwise lose the row that says it is published at all, and start answering that it has never been generated.

### A part the site no longer has

That exception has a cost: a part which will never be built again keeps its row, its objects and its pages for
ever. On the system axis that is what a **decommissioned system** looks like - the model no longer names it, the
partition stops producing its part, nothing asks for a build, and the site goes on serving its pages while the
systems index no longer lists them. Nothing else would clear it: the retention only ever offers what a
successful build published, and nothing under the published sites is expired by age (see
[Operating the bucket](operating-the-bucket.md)).

So a second nightly sweep, on the same schedule, removes what such a part is still publishing - its objects
first, then its records. It is **slow on purpose and guarded twice**:

- a part is removed only once it has published nothing for `jeap.doc.build.departed-part-retention`, which is
  ninety days by default, and
- **a site whose partition produces nothing but the shell is left alone entirely.** An import that failed and
  stored an empty landscape would otherwise read as every system of that site having been decommissioned at
  once.

Together, a landscape that goes wrong has to stay wrong for a quarter of a year before anything is deleted. An
operator who knows a system is gone need not wait:
`DELETE /api/sites/{site}/parts/{part}` does it today, and refuses with `409` for a part the site still has -
see [the API](api.md#removing-a-part-the-site-no-longer-has).

## How a site is published without a gap

The object storage has no transaction to borrow, so the design does not ask it for one:

1. the generated files are written under `sites/<site>/<build>/`, a prefix nothing points at yet - except the
   shared files, which go to `sites/<site>/shared/` and are the same bytes under the same name whichever part
   wrote them. A shared file already stored with those bytes is **not written again**: every part of a
   publication emits the same ninety-odd names, and the stored entity tag is what decides - not that the key
   exists, because a new version of the template does change the fixed-name files there. `sites` is
   `jeap.doc.storage.site-prefix`, and an instance may set it to something else;
2. **one transaction** moves the build to `SUCCEEDED` and records it as the published build of its part - and that
   is the publication of that part;
3. only then are the publications of that part past `jeap.doc.build.retention` deleted.

A reader therefore sees the whole previous publication of a part or the whole new one, never a mixture and
never a gap. Across parts they do see a mixture, and that is deliberate: a part is published when it changes, so
the systems of a site have different ages, and every generated page says which import its content came from.

A build that fails leaves the site published before it exactly as it was, and **removes what it had already
uploaded**: the prefix is named after the build id, so nothing references it and nothing else would ever remove
it - the retention only ever offers what a successful build published, and the bucket expires nothing under the
published sites (see [Operating the bucket](operating-the-bucket.md)). An instance that is *killed* writes
nothing at all, so what it had uploaded does stay. Those objects are served to nobody; they have to be removed by
hand.

## The build workspace

A build works in `jeap.doc.build.workspace-directory/<build>` and deletes it afterwards. It holds one build's
scratch files and outlives nothing, so **it belongs on storage that belongs to this container alone** - the
writable layer of a task on ECS, an `emptyDir` on Kubernetes.

A process that is killed leaves its workspace behind, so the directory is also swept: **a workspace may be
removed when its build is not running**, whichever instance created it. That one rule is what makes the sweep
safe while other instances are building, and it is why the leftovers of an instance that never comes back are
removed by whichever instance builds next. **It runs once per build pass**, before the first slot of it is filled: it is housekeeping over a directory this instance owns alone, and the pass is the one thing that knows when none of its builds has started yet. Running it per build meant the slots of a pass all walked the root at the same time, each removing trees the others were walking.

## What a stop does, and what happens when it cannot

A build runs for minutes, so a deployment lands on one sooner or later. Two things make that survivable, and
they are worth telling apart: **one makes it quiet, the other makes it correct.**

### The stop itself

An instance being stopped destroys the site generator and records what it was doing, before the context destroys
its beans and takes the connection pool with them. It happens in this order, each step on its own and none of
them able to stop the next:

1. **The build is recorded as `ABORTED`** - not `FAILED`. Nothing about the generator is wrong, and the alarm is
   on failures, so a deployment must not page anybody. The meter says `result="aborted"`.
2. **The part's lock is given back**, so another instance may build it at once rather than after the lease.
3. **The build is asked for again**, so it runs within a poll interval instead of waiting for the next upload or
   schedule. The trigger it carried is the one restored.
4. **What it had already uploaded is removed.** Those objects are referenced by nothing - the retention only
   deletes what a *successful* build published - and there is no age rule over the sites to sweep them up
   afterwards, so this step is the only thing that removes them. See
   [Operating the bucket](operating-the-bucket.md) for why the rule that used to is gone.

The whole of it is bounded by `jeap.doc.build.shutdown-timeout` (15 seconds), which is a hard limit rather than
a target: overrunning `spring.lifecycle.timeout-per-shutdown-phase` would let the context destroy the connection
pool while the build thread is still writing, which is the state this exists to avoid.

### The stop timeout of the platform

`spring.lifecycle.timeout-per-shutdown-phase` applies **per phase**, and this service has three that can wait -
the web server's graceful stop, the build's, and the one the scheduler and the architecture import executor
share. At the default of 20 seconds the worst case is therefore about a minute, and **the platform's stop
timeout has to be above it**:

|            |                                                                                                                                   |
|------------|-----------------------------------------------------------------------------------------------------------------------------------|
| ECS        | `stopTimeout` on the task definition, **90** seconds. The default is 30, which lands inside the shutdown and turns it into a kill |
| Kubernetes | `terminationGracePeriodSeconds`, likewise 90                                                                                      |

An architecture import that is running does not spend that last phase's timeout. It takes minutes, so a
deployment would otherwise wait for a run that cannot finish and then interrupt it; instead it is told that the
instance is stopping and gives up between two requests, which costs about the time one request takes. What it
did not import is imported by the next schedule - see [The architecture model](architecture-import.md).

### When it cannot record anything

A container that is killed outright - `stopTimeout` too short, an out-of-memory kill, a host failure - writes
nothing at all. **The recovery does not depend on it.** What is left behind is a build still marked as `RUNNING`,
and that row is itself the evidence that a build is owed:

- its part's lock is leased for `jeap.doc.build.lock-lease` (2 minutes) and extended in the background only
  while an instance is alive to extend it, so the lock frees itself two minutes after the instance dies;
- the next instance to poll takes that lock, marks the run `ABANDONED`, counts `jeap.doc.build.abandoned`, and
  **builds the part again as `RECOVERY`** - the request cannot say a build is owed, because it was claimed when
  the build started, so the row says it instead;
- its workspace is swept, because a build that is not running no longer protects its directory.

So a killed instance costs a site about two and a half minutes and one `abandoned` count. A build that was
itself a `RECOVERY` and is lost again is **not** retried a second time: one automatic attempt is a crashed
instance, two in a row is a build that kills whatever runs it, and repeating it would be a crash loop.

## When something is wrong

**Every line one build logs names it.** An instance builds up to `jeap.doc.build.max-concurrent-parts` parts at
once and the generator's output is pumped into the log under one thread name for all of them, so the thread name
says nothing about which build a line came from. Three fields do:

| Field        | What it is                                        |
|--------------|---------------------------------------------------|
| `docSite`    | The site being published                          |
| `docPart`    | The part of it: one system, or the shell          |
| `docBuildId` | The build, which is also `documentation_build.id` |

They are on everything the build does - the workspace, the site generator's own output including its `[PERF]`
lines, and the line that says it failed - so a performance trace is a filter on `docBuildId` rather than a sum
matched against a build row. They are set for the duration of one build and cleared with it: the slots share a
thread pool, and a value left behind would attribute the next build's lines to this part.

The deployed log format renders every field of the diagnostic context as a field of the JSON line. The
human-readable console format that a local run uses does **not** - its pattern prints the trace and span only -
so these are read in CloudWatch rather than in a terminal.

|                                               |                                                                                                                                                                                                                                                                                                                                                                                                        |
|-----------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **The site is not updating**                  | `GET /api/sites` answers it: whether it is published on upload, what is pending, what is running and what was last built. What publishes a site hourly is the architecture import, so an import that is failing is a site that stops changing - `GET /api/architecture/environments` says when each environment was last read - see [the imports](api.md#reading-what-the-imports-have-been-doing)                                                                                    |
| **Builds are failing**                        | `documentation_build.failure_reason` carries the last lines of the generator's output. `jeap_doc_build_seconds_count{result="failed"}` is the counter                                                                                                                                                                                                                                                  |
| **A build hangs**                             | It is given up on after `jeap.doc.build.timeout` and the process tree is killed. The build is failed, and counted as `jeap_doc_build_seconds_count{result="timed_out"}` rather than among the failures. If that happens repeatedly, look at the memory the container has - see [The site image](site-image.md) - and at how close the builds that still finish are running to the budget, which `jeap_doc_build_timeout_seconds` is published for                                                                                                                                                                                                                |
| **A build is slow, or grows**                 | The first knob is `jeap.doc.build.ssg-task-size` where the pool is on: the static generation is where a large part's time goes, and a task of a hundred pages is less than half the time a task of ten takes. Then: the `[PERF]` lines say how long each phase of the generator took and what the Node heap held before and after it, nested by phase - so the phase responsible has a name. They are logged at `DEBUG` with the rest of the generator's output: turn `ch.admin.bit.jeap.doc.sitegenerator.NodeProcess` down to `DEBUG` to read them, and filter on `docBuildId` or `docPart` for the trace of one build. `jeap.doc.build.perf-log` decides whether they are produced at all |
| **The generator exits with 137**              | The container's memory limit killed it. `max_over_time(jeap_doc_container_memory_used_bytes[15m])` shows how far it climbed, and `jeap_doc_container_memory_oom_kills_total` counts the kills - see [Observability](observability.md#the-memory-of-the-container) and [The site image](site-image.md) for what to size                   |
| **`GET /` answers 503**                       | Nothing has been published for that site yet. It is not a wrong URL: the first successful build answers it                                                                                                                                                                                                                                                                                             |
| **Nothing is picked up at all**               | `jeap_doc_build_request_age_seconds` grows. Either no instance is running the schedule, or a lock is held by an instance that has gone - which resolves itself within `jeap.doc.build.lock-lease`. A running architecture import is not a cause: the imports have a thread of their own and never hold a scheduler thread (they did once, when every scheduled task ran on the lock keep-alive thread) |
| **`jeap.doc.build.abandoned` keeps counting** | Containers are being killed rather than stopped. Check the platform's stop timeout against the budget above, and the memory the container has                                                                                                                                                                                                                                                          |
| **A site stopped rebuilding after a crash**   | Look for a build with `trigger_kind = RECOVERY` and state `ABANDONED`: the automatic retry was used up, which means the build kills the instance running it. It waits for an upload, its schedule, or a `POST /api/sites/{site}/builds`                                                                                                                                                                |

What to alarm on, and the rest of the meters, is [Observability](observability.md).

## Reaction graphs

See [Reaction graphs](reaction-graphs.md) for the published snapshot format, embedded viewers,
the Reaction Graph Explorer, local search and shared links.

## Related

- [Structure templates](structure-templates.md) - what a template is and how to add one
- [The scheduled jobs](scheduled-jobs.md) - the poll, the import and what else runs on its own
- [Configuration](configuration.md) - the sites, their environments and the build
- [Observability](observability.md) - the meters and what to alarm on
- [The site image](site-image.md) - how an image with the site generator is built
- [Operating the bucket](operating-the-bucket.md) - what has to expire and what must not
- [Uploads](uploads.md) - what happens before a build
