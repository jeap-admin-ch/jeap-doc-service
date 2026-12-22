# Importing the Deployment Log Service

**Contents**

- [What is read, and stored](#what-is-read-and-stored)
- [Three runs](#three-runs)
- [Unchanged resources are not read again](#unchanged-resources-are-not-read-again)
- [The webhook](#the-webhook)
- [One import at a time](#one-import-at-a-time)
- [When something goes wrong](#when-something-goes-wrong)
- [What it reports about itself](#what-it-reports-about-itself)
- [Related](#related)

## What is read, and stored

The Deployment Log Service's `/docs-api` records which version of which component is deployed on which
environment, and every deployment that got it there. The import copies it into this service's own tables, so
that nothing a page shows depends on the Deployment Log Service answering at that moment.

| Resource                                       | Stored as                                                                                                                           |
|------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------|
| `environments`                                 | One row, as it arrived                                                                                                              |
| `systems` and `jira-projects`, the two indexes | One row each, as it arrived                                                                                                         |
| `systems/{system}/current-state`               | One row per system, as it arrived                                                                                                   |
| `systems/{system}/version-flows`               | One row per system, as it arrived                                                                                                   |
| `jira-projects/{project}/issues`               | One row per Jira project, as it arrived                                                                                             |
| `deployment-days/{day}`                        | One row per day, with its entity tag and the number of deployments                                                                  |
| every deployment of a day                      | One row per deployment: its key columns (identifier, day, system, component, environment, start, tag) and its payload as it arrived |

Like the Governance Service and unlike the architecture model there is no environment: one Deployment Log
Service records the deployments of every environment, so it is read once per instance.

**Every deployment the Deployment Log Service retains is kept**, however old. A deployment is removed only when
the Deployment Log Service no longer has it: when its day no longer lists it, or the day is gone.

A site of `content: deployment-log` is published from what is stored - see
[The deployment site](deployment-site.md). The import asks for builds of the parts of every such site.

**One deployment is also read live**, by the details page of a deployment:
`GET /ui-api/deployment-log/deployments?externalId={externalId}` reads the published fields from the stored
deployment: those the deployment pages in Confluence showed, and no others. It needs no site rebuild. See [the API](api.md#the-details-of-a-deployment).
It is open, and answers only where a site shows the deployment log: on an instance without a site of
`content: deployment-log`, it answers `404` for every deployment.

**So is the list of a stage**, by its stage page: `GET /ui-api/deployment-log/stages?environment={environment}`
reads the newest stored deployments of one environment, so a deployment changes the list without a build. See
[the API](api.md#the-deployments-of-a-stage). It is open too, and answers `204` where no site shows the
deployment log.

## Three runs

| Run    | When                                                              | What it reads                                                                                                                                                                                      |
|--------|-------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Scoped | On every [webhook](#the-webhook) call                             | Only what the call names: the deployment, the version flows of its system, its current state if the call changed what is deployed, and the issues of the Jira projects a finished deployment names |
| Hourly | `jeap.doc.deploymentlog.import.cron`, default `0 15 * * * *`      | The environments, both indexes and what moved in them, and the days of the last `jeap.doc.deploymentlog.import.days-back` (90) days                                                                |
| Full   | `jeap.doc.deploymentlog.import.full-cron`, default `0 30 2 * * *` | The same over **every** day. The hourly schedule also runs a full import until one has ended with nothing failed - skipped items allowed, which would otherwise keep it from ever ending.          |

The schedules are the safety net. They find what a lost webhook call left out, and what no call reports: a
system renamed or merged, a deployment deleted by the Deployment Log Service's data retention. **Empty or `-`
means never.**

Both schedules check stored days missing from the index **within the requested window**. A `404` from the
day endpoint removes the day and its deployments. The hourly window never expires older deployments.
A changed day is replaced whole, so deployments no longer listed on that day disappear too.

**After every hourly and full run that did not fail entirely, a build is asked for** - of every part of every site whose
content is published by this import - even when nothing was stored. The windows a page shows, such as the last
days of deployments, are measured back in whole days from the start of today and move at midnight without
any change of the data. A build over content
that did not move is skipped by its digest. A scoped run asks for builds only when it stored something, and
only of the shell and the parts of the systems and Jira projects its calls named, and of every part that has
never been published - see [the deployment site](deployment-site.md#when-it-is-generated).

## Unchanged resources are not read again

Every resource except the days index supports conditional reads. The import sends the stored tag in
`If-None-Match`, quoting a deployment tag when it came from a JSON body rather than an HTTP header.

1. The environments and both indexes are read conditionally. An index that answers `304` is unchanged, and
   nothing it lists is read.
2. Of the entries a changed index lists, only those whose own tag differs from the stored one are read.
   Each changed resource is stored before fetching the next. The index and its removals are committed together
   only when all entries have been accounted for.
3. The days index is read for the window of the run. Days with changed or missing tags and days missing from the index
   are read - `jeap.doc.deploymentlog.import.day-concurrency` (4) at a time, each written in a transaction of
   its own.

The Deployment Log Service computes its systems and Jira indexes in the background, so an entry may lag behind
its resource by a few minutes. A resource that answers `304` against a tag the index does not list yet is
simply still current. The days index lags by moments only.

When a systems or Jira index omits a stored resource, the import checks that resource directly. Only a
`404` confirms removal. Until all omissions are confirmed, the old index tag and the resources are kept.
This also applies to an empty list. A missing or malformed list is an import failure, not an empty list.

## The webhook

`POST /api/deployment-log/webhook` is called by the Deployment Log Service when a deployment or undeployment
starts and when it finishes - see [the API](api.md#reporting-a-deployment) and
[Security](security.md#the-deployment-log-webhook). It answers `202` at once; the import runs afterwards, on a
thread of its own.

- **A repeated event ID is ignored** for a day. The IDs are kept in memory, per instance, up to 100,000 of
  them. A redelivery that reaches another instance is imported there, and costs next to nothing: a deployment already stored with the tag the call names is not read at all.
- **Calls that arrive while an import runs are read together** afterwards: their scopes are merged, so ten calls
  about one system read its version flows once.
- **A deployment that does not yet carry the tag the call named is read once more** after
  `jeap.doc.deploymentlog.import.replica-lag-pause` (`PT1S`). The Deployment Log Service reads from a read
  replica, which may lag its writer when the call arrives. Either way the deployment's day is marked stale, so
  the next hourly run reads the whole day again.
- **A call that cannot identify its scope** is logged as a `WARN` and requests a full run instead. This includes
  unknown event types, missing or invalid days, and deployment or system names containing control characters.
  The service does not look up a rewritten name.

## One import at a time

The three runs share one single-threaded pickup and one lock, `deploymentLogImport`, leased for five minutes and
kept alive while it is held, so a full run that takes longer keeps it. A scheduled run that does not get the
lock does nothing: every instance's schedule fires at once, and one of them importing is enough. A request
from a webhook or operator stays pending on lock contention and is retried after 30 seconds.
If an import throws unexpectedly, the pickup keeps its work for a retry after the same delay. A failed
webhook import does not prevent an already requested scheduled or operator import from running.

`POST /api/deployment-log/imports` asks this instance for a full run now, for an operator who does not want to
wait for the night - see [the API](api.md#the-deployment-log-imports).

## When something goes wrong

Nothing an import does can fail a build: what is stored stays, and so does the site published from it.
After five consecutive upstream failures, the import stops starting further day reads or scoped requests.
Reads already in flight finish. One error reports how much work was not attempted; the next reconciliation
can pick it up.

| Situation                                                                                    | What happens                                                                                                                                                        |
|----------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| The Deployment Log Service is unreachable, or answers an error                               | That step - the environments, an index, the days - fails and is logged as an `ERROR`; the other steps run. The run is `PARTIAL`, or `FAILED` when no step succeeded |
| An index lists an entry without a name or a tag                                              | The whole index is refused; what is stored is kept. An entry left out would be taken as withdrawn                                                                   |
| One resource of an index cannot be used (too large, no tag, a redirect)                      | What could be read is stored, the index and its removals are not, and the index is read again next time. The run is `PARTIAL`                                       |
| A day lists a deployment without an identifier, start, system, component, environment or tag | The day is not replicated; what is stored for it is kept. A day is replaced whole, and a deployment left out would be deleted                                       |
| A day answers `404`                                                                          | No deployment started on it any more; its stored deployments are removed                                                                                            |

`ERROR` and not `WARN` for an unreachable Deployment Log Service, as for the governance import: it is a
dependency the operators of this service alarm on.

## What it reports about itself

`jeap_doc_deploymentlog_import_last_success_age_seconds`, tagged `run` (`hourly` or `full`), is the one to alarm
on. It is bound only where a Deployment Log Service is configured.

```promql
# The hourly import has not succeeded for three hours - or never has, which reads as NaN.
jeap_doc_deploymentlog_import_last_success_age_seconds{run="hourly"} > 3 * 3600
  or jeap_doc_deploymentlog_import_last_success_age_seconds{run="hourly"}
     != jeap_doc_deploymentlog_import_last_success_age_seconds{run="hourly"}
```

Beside it: `jeap.doc.deploymentlog.import` times one run and tags it with `run` and `result`,
`jeap.doc.deploymentlog.import.items` counts what was stored, confirmed unchanged, removed or skipped per `item`
(`resource`, `day`, `deployment`), and `jeap.doc.deploymentlog.deployments` reports the count at the last
scheduled run that completed without a failed step. A run that only skipped unusable items still reports
`PARTIAL` and the reason, but refreshes the count and the last-success time. A run with a failed step
refreshes neither. The count is `NaN` before the first successful scheduled run.

`jeap.doc.deploymentlog.webhook.publication`, tagged `site`, times how long a deployment took from the webhook
call to the publication of each part of the deployment site that shows it: one sample per part. It starts at
the first call of the scoped import that stored the change, since later calls are merged into it, and is
recorded only when that build really published its part. A build its digest skipped records nothing, and neither does an import that changed
nothing, since no build is asked for. A webhook call the import cannot map to what it names leads to a full
import, which is not measured.

**What each run did** is on its row of `deploymentlog_import` and is answered by
`GET /api/deployment-log/imports`: when it last ran and succeeded, `CHANGED`, `UNCHANGED`, `PARTIAL` or `FAILED`,
and why it did not succeed.

## Related

- [API](api.md#reporting-a-deployment)
- [Security](security.md#the-deployment-log-webhook)
- [The deployment site](deployment-site.md)
- [Configuration](configuration.md#the-deployment-log-service)
- [The scheduled jobs](scheduled-jobs.md)
- [Observability](observability.md#the-deployment-log-import)
- [Importing the Governance Service](governance-import.md) - the same shape of import, over the scoring runs
