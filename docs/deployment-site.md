# The deployment site

**Contents**

- [Configuring it](#configuring-it)
- [Its pages](#its-pages)
- [Its parts](#its-parts)
- [The details of a deployment](#the-details-of-a-deployment)
- [Links into the architecture documentation](#links-into-the-architecture-documentation)
- [How much is listed](#how-much-is-listed)
- [When it is generated](#when-it-is-generated)
- [Related](#related)

This page is about **the site the deployment-log import publishes**: its configuration and its pages. For what
is read from the Deployment Log Service and when, see
[Importing the Deployment Log Service](deployment-log-import.md).

## Configuring it

A site with `content: deployment-log` is generated entirely from what the deployment-log import stored. It has
no upload and no structure template. It is built in [parts](#its-parts): a shell, a part per system and a part
per Jira project. It has **no environments**, because one Deployment Log Service records the deployments of
every stage:

```yaml
jeap:
  doc:
    sites:
      deployments:
        title: Deployments
        per-environment: false
        content: deployment-log
        publish-on-upload: false
```

The service refuses to start where such a site has environments, or where `jeap.doc.deploymentlog.url` and
`jeap.doc.deploymentlog.client-registration` are not configured. Without the import, nothing would ever publish
the site. `publish-on-upload` has no effect, since nothing is uploaded for this content. Its parts are small, so
the site needs no [`build.slots`](configuration.md#one-build-of-a-part-at-a-time-and-a-sites-weight-in-build-slots)
above `1`, the default. See
[Configuration](configuration.md#the-deployment-log-service) for the upstream and for the
[limits of the lists](configuration.md#the-deployment-site).

## Its pages

Every segment below is a slug. Names are given slugs in their natural order, ignoring case, so the same names
always get the same slugs. Names that differ only in case are one name, as the Deployment Log Service compares
them. Unlike the governance site, the deployment site cannot leave a system out. A second name with the slug of
an earlier one gets a numbered slug, such as `orders-2`, and a name without a letter or digit gets `x`.

| Page            | Path                                       | Shows                                                                                                                                                                               |
|-----------------|--------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Start           | `/`                                        | What the site shows, with links to the systems, the stages and the changes                                                                                                          |
| Systems         | `systems/`                                 | Every system, by group, with its components                                                                                                                                         |
| System overview | `systems/<system>/`                        | Group, aliases and architecture links; the current state, a row per component running somewhere and a column per environment; the history's counts                                  |
| History         | `systems/<system>/history/<environment>/`  | The deployments of the system on one environment, the newest first. Only where the system has a deployment there                                                                    |
| Component       | `systems/<system>/components/<component>/` | The versions of the component as they moved through the stages, the most recently deployed first, each with its latency and its deployments. Only for a component with a deployment |
| Stages          | `stages/`                                  | Every environment, in staging order                                                                                                                                                 |
| Stage           | `stages/<environment>/`                    | The recent deployments of all systems on one environment, the newest first, read live - see below                                                                                   |
| Changes         | `changes/`                                 | Every Jira project with an issue deployed within `changes.activity-period`                                                                                                          |
| Jira project    | `changes/<project>/`                       | The issues of the project deployed recently, those not yet on a productive environment first, with the highest stage each reached and failed on                                     |
| Jira issue      | `changes/<project>/<issue>/`               | The deployments whose changelog names the issue, the newest first. Only for the most recently active issues                                                                         |
| Deployment      | `deployment/?id=<external ID>`             | The details of one deployment - see below                                                                                                                                           |

The start time of every listed deployment links to its details. A cell of the current state shows the version
and when it was deployed, and that time links to the details of the deployment. The latency of a version is the time from its first successful deployment on
the first stage of the version flows to its first successful deployment on the last one; the Deployment Log
Service names both stages and computes the latency.

**A cell of the current state is colored by how it compares with the next stage**, as the Deployment Log
Service marks it. A legend below the table explains the colors whenever a cell has one. Development
environments are not compared.

| Marking              | Color  | Legend                                     |
|----------------------|--------|--------------------------------------------|
| `CONSISTENT`         | green  | Same version on all non-development stages |
| `LOWER_NEXT_STAGE`   | yellow | Higher version than on the next stage      |
| `MISSING_NEXT_STAGE` | blue   | Missing on the next stage                  |
| `NONE`, or none      | none   | -                                          |

The colors are the [cell tones](custom-documentation.md#where-a-page-lands) of the site template, and a toned
cell carries its legend text for screen readers.

**A component page draws its versions as a diagram** above the list. The stages are side by side and time
runs from the bottom up. Each version is a line through its deployments, and each deployment is a point that
links to its details. The diagram shows exactly what the list below it lists: the same versions and the same
deployments, within the same [limits](#how-much-is-listed). The diagram is drawn in the reader's browser from data
the page carries; see [the blocks of the deployment site](generation.md#the-blocks-of-the-deployment-site).

The values come from the Deployment Log Service as they were delivered. Upstream text is shown as text, never
as markup: the pages are written through the same Markdown writer as every other generated page.

## Its parts

The site is published as several builds, one per part, so that a deployment rebuilds only the pages it changes.
See [Generating the documentation](generation.md#what-a-build-is) for what a part is.

| Part             | Answers for        | Pages                                                                                 |
|------------------|--------------------|---------------------------------------------------------------------------------------|
| `shell`          | everything else    | The start page, the systems index, the stages, the changes index and the details page |
| `system-<slug>`  | `/systems/<slug>/` | The system overview, its histories and its component pages                            |
| `changes-<slug>` | `/changes/<slug>/` | The Jira project view and its issue views                                             |

- **The parts come from the systems and the Jira projects indexes** the import stored, never from an
  architecture model. Their slugs are the slugs of the pages, so a part follows from its identifier alone.
- **A Jira project is on the site only while it is active**: while one of its issues was deployed within
  `changes.activity-period` (30 days by default, at most `max-age`). The index lists every project a changelog
  has ever named, misspelt keys of old commit messages too; an inactive one would only add an empty page and an
  entry in the navigation. A project that turns inactive leaves the site like a project the index no longer
  lists, and comes back with its next deployment. The Confluence pages of the Deployment Log Service list the
  projects the same way.
- **The stages are in the shell, and a deployment does not change them.** A stage page reads its list live,
  see [The list of a stage](#the-list-of-a-stage). So a deployment changes the shell only where it adds a system,
  a component, an environment or an active Jira project.
- **A system or Jira project the Deployment Log Service no longer lists** leaves the site. A request for its part
  that is still pending builds a placeholder page, which links to the systems and the changes. The part is
  removed once it has departed - see [Generating the documentation](generation.md#a-part-the-site-no-longer-has).
- **The search covers the whole site**, whatever part a page is in - see [Search](search.md).
- **The parts are built without the diagram plugins** - PlantUML, Mermaid and the reaction views. No page of the
  site has a diagram they draw, and each plugin adds to the fixed cost of every build. The version flow, the
  details and the cell tones are components of the site template and stay.

### The navigation

**The shell's sidebar lists every part.** The Systems category links to every system's part, the Changes
category to every Jira project's part.

**Inside a system's or a Jira project's part, the sidebar shows that part's own pages** among fixed links to the
start page, the systems, the stages and the changes: a system's pages under Systems, before Stages and Changes, and
a Jira project's under Changes, as they sit in the shell's tree. Another system is reached through the systems
index. Every link from one part into another loads a page, as links between parts always do.

**No page has a table of contents, and the pages take the whole width beside the sidebar.** The pages are tables
with few headings, so the table of contents on the right would only take width from them; the content writer
hides it (`hide_table_of_contents`) and asks the site template for the whole width (`wideContent` in
`site.json`), so that the columns wrap as little as the window allows. Other sites keep the theme's reading
width.

## The list of a stage

A stage page reads its list of deployments once it has loaded, from
[`GET /ui-api/deployment-log/stages`](api.md#the-deployments-of-a-stage), rather than carrying it. Every
deployment changed the list, so the stage pages were generated again for every deployment, and the whole shell
with them. The page now carries its heading, the period it covers and a placeholder that names its environment.

The list has the columns the generated one had: the start, linking to the deployment's details, the system and
the component, each linking to its page, the version, the deployment types, the state, the duration and who
started it. Below it, the page says how many deployments of the period are not listed. The list can be sorted
and filtered as a generated table can. The search finds the page by its heading and its period, not by the
deployments it lists: it indexes the Markdown, and skips the placeholder as it skips every fence. Where the read
fails, the page says so.

## The details of a deployment

The site has **one** details page, `deployment/`, rather than a page per deployment: a page per deployment would
be most of the site, and most of its build. The page names the deployment in its address, `?id=` and the
identifier the Deployment Log Service gave it. Once the page has loaded, it reads the deployment from
[`GET /ui-api/deployment-log/deployments`](api.md#the-details-of-a-deployment). That read is answered from what
the import stored, so a deployment is shown as soon as it is stored, without a build.

The page shows what the deployment pages in Confluence showed, in their order: the system and the component,
the deployment types, the version with its commit, the sequence, the environment, the platform, the state and
its message, start, end and duration, who started it, the deployment unit, the identifier and the Remedy change.
Below them are the deployment's links, its build jobs, its properties and its changelog: the version it is
compared to, the comment and the Jira issues, each linking into Jira and, where it has one, to its view on this
site. A deployment without a changelog says why there may be none; an undeployment has none to show. The system
and the component link to their pages on this site. These links lead to the pages of each part's newest
publication: the build of a part stores which pages it wrote once the part is published. A page whose part is
not published yet is not linked, and before the first publication the page shows the details without links.
Nothing else of what the Deployment Log Service delivered is
shown: the read API publishes no more - see [Security](security.md). Times are written in the zone the lists are
written in - the time zone of the doc service - so a deployment shows the same time in a list and on its details
page.

It keeps the sidebar, so a reader arriving from a link can go on from it, but it is not an entry of the sidebar,
and the search does not index it: without a deployment to show it shows nothing. Once the deployment has loaded,
the sidebar marks where it belongs: its system, under the opened Systems category, or, for a system without a
page, its stage under Stages. One mark, because the sidebar keeps one category open at a time; the page itself
names the environment. It says so instead of the
details in three cases:

| Case                         | What the page says                                                                                             |
|------------------------------|----------------------------------------------------------------------------------------------------------------|
| The address names none       | No deployment is named. This page shows a deployment when its address names one, as the links of the lists do. |
| The deployment is not stored | This deployment is not known. A deployment recorded moments ago appears after the next import.                 |
| The read fails or times out  | The details of this deployment could not be loaded. The rest of the site is not affected; try again later.     |

A deployment keeps its details however old it is. The [limits](#how-much-is-listed) decide only what the lists
show.

## Links into the architecture documentation

The system overview and the component page link into the architecture documentation where a component leads
there. Nothing else on the site does, and the details page does not: the component's page is one step away.

- **The architecture site** is the `default` site where its content is `system-documentation`, and otherwise the
  first site in configuration order whose content is. An instance without one has no architecture links.
- **A component is matched by its name**, ignoring case, in the architecture model of that site's main
  environment first, and otherwise in the first other environment whose model has a component of that name.
  The one architecture system that holds the name there is the component's owner. A name that two systems hold
  has no owner, because a link could lead to the wrong one.
- **A system is never matched by its name or aliases**: the Deployment Log Service and the architecture
  repository may name the same system differently. The system overview links to every architecture system
  that owns one of its components, the one owning most first.

A link is an absolute URL, because the architecture site is another site and outside this build's link check.
Before any model was imported there are no architecture links, and the deployment site is published all the
same.

## Excerpts on the architecture pages

The architecture site's system and component pages show a live excerpt of the deployment site: the current
version per environment and the latest deployments of their components, read in the reader's browser from
[`GET /ui-api/excerpts/deployments`](api.md#the-deployment-excerpt) - see
[Generating the documentation](generation.md#the-live-excerpts-on-a-systems-and-a-components-page). A deployment
shows there as soon as the import stored it; no page of either site is built for it.

The excerpt links into this site - a system to its overview, a component to its page with the version flow, a
version to its details - to the pages of the newest publication of each part. Where an instance
has more than one site of `content: deployment-log`, `jeap.doc.deploymentlog.excerpts.site` names the one the
excerpts link into, and the service does not start without it. An instance without such a site shows no
deployment excerpt.

## How much is listed

The lists of the site are bounded, so that a long-lived landscape does not make the site grow without end. The
limits are the `jeap.doc.deploymentlog.presentation.*` properties - see
[Configuration](configuration.md#the-deployment-site). Every period is counted back from the start of the day
of the build, in the time zone of the service: whole days, so a list does not move by the hour while the data
stands still.
Where a limit cuts a list, the page says how many entries are shown and how many are not listed. The current
state on the system overview is shown however old it is.

These limits only decide what is listed. Nothing is deleted because of them: every deployment the import stored
keeps its details.

## When it is generated

| Import                       | Asks for                                                                                                          |
|------------------------------|-------------------------------------------------------------------------------------------------------------------|
| Scoped, after a webhook call | The shell, the parts of the systems and Jira projects the calls named, and every part that was never published    |
| Hourly and full              | Every part, as a publication                                                                                      |

A scoped import asks only when it stored something. A deployment changes the pages of its system, the pages of
the Jira projects its changelog names, and the shell only where it adds a system, a component, an environment or
an active Jira project: the stage pages read their lists live. A system or Jira project the
indexes do not list yet has no part; the next hourly import reads the indexes and asks for it.

A part that has never been published is asked for by a scoped import too. The new shell must not replace the
earlier publication before such a part is published, or nothing serves its pages. That is the first publication
after an upgrade from a whole-site publication: without it, the first webhook call would publish the new shell
with only the parts it named.

The hourly and the full import ask every time, even when no data changed: the windows a page shows move at
midnight. A part over content that did not move is skipped by its digest, so an hour rebuilds only the parts
whose data changed, and the first run of a day also the parts whose windows moved. **A full publication** -
after a release that changes the site template or what is written, since the digest covers both - builds every
part. A release that changes neither builds none - see
[what a release rebuilds](generation.md#what-a-release-rebuilds). The earlier publication of each part is served until its new one is published.

**A build that a webhook call asked for is started first**, before builds asked for without one. A deployment
reported during a full publication is therefore built before the remaining parts of the publication - see
[the pick-up order](generation.md#how-an-instance-builds-a-pass).

Each part build that a webhook call asked for, and that published its part, records how long it took from the
first call to publication - `jeap.doc.deploymentlog.webhook.publication`, see
[Observability](observability.md#the-deployment-log-import).

## Related

- [Importing the Deployment Log Service](deployment-log-import.md)
- [Configuration](configuration.md#the-deployment-site)
- [The REST API](api.md#the-details-of-a-deployment), and [its deployment excerpt](api.md#the-deployment-excerpt)
- [Search](search.md)
