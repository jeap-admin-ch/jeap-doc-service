# API

The doc service's REST API lives under `/api` and is authenticated with a bearer token.

The API is described with OpenAPI. The jEAP Swagger starter serves the description at `/api-docs` and the Swagger
UI at `/swagger-ui.html`; both are switched off unless the instance sets `jeap.swagger.status` (see
[Configuration](configuration.md)).

## Overview

| Method   | Path                                                   | Role                                                                                                    | Answers             | What it does                                                                                                                                                            |
|----------|--------------------------------------------------------|---------------------------------------------------------------------------------------------------------|---------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `PUT`    | `/api/uploads/docs/{uploadId}`                         | `<system-name>_%<system>_@uploads_#write`, `<system-name>_%<site>_@site-uploads_#write` for `site-docs` | `201`, `200`, `422` | Stores a documentation set - [Uploading a documentation set](#uploading-a-documentation-set)                                                                            |
| `GET`    | `/api/uploads/docs/{uploadId}?system=` or `?site=`     | `<system-name>_%<system>_@uploads_#write`, `<system-name>_%<site>_@site-uploads_#write` with `site`     | `200`               | The state of one upload - [Reading the state of an upload](#reading-the-state-of-an-upload)                                                                             |
| `POST`   | `/api/uploads/docs/validation`                         | `<system-name>_%<system>_@uploads_#write`, `<system-name>_%<site>_@site-uploads_#write` for `site-docs` | `200`, `422`        | Whether a path tree would be accepted - [Validating a documentation set](#validating-a-documentation-set)                                                               |
| `DELETE` | `/api/docs/custom/sets`                                | `<system-name>_%<system>_@uploads_#write` or `<system-name>_@sites_#admin`                              | `200`, `400`, `404` | Removes one documentation set - [Removing custom documentation](#removing-custom-documentation)                                                                         |
| `DELETE` | `/api/docs/custom/subjects`                            | `<system-name>_%<system>_@uploads_#write` or `<system-name>_@sites_#admin`                              | `200`, `400`        | Removes everything documented for one subject - [Removing custom documentation](#removing-custom-documentation)                                                         |
| `DELETE` | `/api/docs/custom/systems`                             | `<system-name>_@sites_#admin`                                                                           | `200`, `400`        | Removes everything documented for one system - [Removing custom documentation](#removing-custom-documentation)                                                          |
| `DELETE` | `/api/docs/custom/sites`                               | `<system-name>_%<site>_@site-uploads_#write` or `<system-name>_@sites_#admin`                           | `200`, `400`, `404` | Removes the tree of a static site - [Removing custom documentation](#removing-custom-documentation)                                                                     |
| `POST`   | `/api/sites/{site}/builds`                             | `<system-name>_@sites_#admin`                                                                           | `202`               | Asks for the site to be published - [Asking for a site to be published](#asking-for-a-site-to-be-published)                                                             |
| `POST`   | `/api/sites/{site}/parts/{part}/builds`                | `<system-name>_@sites_#admin`                                                                           | `202`               | Asks for one part to be published - [Asking for one part to be published](#asking-for-one-part-to-be-published)                                                         |
| `GET`    | `/api/sites`                                           | `<system-name>_@sites_#read`                                                                            | `200`               | The state of every configured site - [Reading the state of the sites](#reading-the-state-of-the-sites)                                                                  |
| `GET`    | `/api/sites/{site}`                                    | `<system-name>_@sites_#read`                                                                            | `200`               | The state of one site - [Reading the state of the sites](#reading-the-state-of-the-sites)                                                                               |
| `GET`    | `/api/sites/{site}/parts`                              | `<system-name>_@sites_#read`                                                                            | `200`               | The parts of a site and their state - [Reading the parts](#reading-the-parts)                                                                                           |
| `DELETE` | `/api/sites/{site}/parts/{part}`                       | `<system-name>_@sites_#admin`                                                                           | `204`               | Removes a part the site no longer has - [Removing a part the site no longer has](#removing-a-part-the-site-no-longer-has)                                               |
| `GET`    | `/api/sites/{site}/parts/{part}/builds`                | `<system-name>_@sites_#read`                                                                            | `200`               | The builds of one part - [Reading the parts](#reading-the-parts)                                                                                                        |
| `GET`    | `/api/sites/{site}/builds`                             | `<system-name>_@sites_#read`                                                                            | `200`               | The builds of a site, newest first - [Reading the builds](#reading-the-builds)                                                                                          |
| `GET`    | `/api/sites/{site}/builds/{buildId}`                   | `<system-name>_@sites_#read`                                                                            | `200`               | One build - [Reading the builds](#reading-the-builds)                                                                                                                   |
| `POST`   | `/api/architecture/imports`                            | `<system-name>_@sites_#admin`                                                                           | `202`, `429`        | Asks for every architecture repository to be imported - [Asking for the architecture repository to be imported](#asking-for-the-architecture-repository-to-be-imported) |
| `POST`   | `/api/architecture/environments/{environment}/imports` | `<system-name>_@sites_#admin`                                                                           | `202`, `429`        | Asks for one environment's import - [Asking for the architecture repository to be imported](#asking-for-the-architecture-repository-to-be-imported)                     |
| `GET`    | `/api/architecture/environments`                       | `<system-name>_@sites_#read`                                                                            | `200`               | What the imports have been doing - [Reading what the imports have been doing](#reading-what-the-imports-have-been-doing)                                                |
| `POST`   | `/api/governance/webhook`                              | `<system-name>_@governance-notifications_#write`                                                        | `202`, `400`        | Reports a completed scoring run of the Governance Service - [Reporting a completed governance scoring run](#reporting-a-completed-governance-scoring-run)               |
| `POST`   | `/api/deployment-log/webhook`                          | `<system-name>_@deployment-log-notifications_#write`                                                    | `202`, `400`        | Reports a deployment that started or finished - [Reporting a deployment](#reporting-a-deployment)                                                                       |
| `GET`    | `/api/deployment-log/imports`                          | `<system-name>_@sites_#read`                                                                            | `200`               | What the deployment-log imports have been doing - [The deployment-log imports](#the-deployment-log-imports)                                                             |
| `POST`   | `/api/deployment-log/imports`                          | `<system-name>_@sites_#admin`                                                                           | `202`, `404`, `503` | Asks for a full deployment-log import - [The deployment-log imports](#the-deployment-log-imports)                                                                       |

Every endpoint answers `401` without a valid token and `403` with a token that lacks the role; the upload role is
checked for the system named in the request. Everything outside `/api` is the documentation site itself.

Everything below `/api/uploads` is an upload, and the segment after it says **what kind of thing is uploaded**.
Documentation is the first kind; another kind - assets a documentation site needs next to its Markdown - would get
its own segment rather than a parameter on this endpoint.

## Uploading a documentation set

```
PUT /api/uploads/docs/{uploadId}
Content-Type: application/zip
Content-Length: 184320
Authorization: Bearer ...
```

The body is the ZIP archive of the documentation set. Everything that describes it travels as query parameters,
named like the keys of the doc workflow configuration a repository writes, so the workflow passes its
configuration through instead of translating it.

**The set is checked before it is stored.** Its list of paths is read off the archive and held against the
rules of its structure template, and a set that breaks one is answered `422` with the findings, having stored
nothing - see [the responses](#responses) and
[What an upload is validated against](upload-validation.md).

`{uploadId}` is a UUID the client chooses, and it is the **idempotency key**: repeating an upload under the same
id never publishes a second documentation set - see [Uploads](uploads.md#idempotency-what-a-retry-does).

**`Content-Length` is mandatory.** It lets a bundle that is too large be rejected before it is transferred, it is
what the object storage is told to expect, and it is what a body cut short is recognised by; a request without it
is answered with `411`. Every client that uploads a file sends it (`curl --data-binary @file` and `curl -T file`
do).

### Parameters

| Parameter           | Required                             | Value                                                                                                 | Example                                                         |
|---------------------|--------------------------------------|-------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------|
| `{uploadId}` (path) | yes                                  | UUID the client chooses, so an upload can be retried under it                                         | `8f1c9a2e-6a1a-4a5f-9a5e-2b0f9a3c1d77`                          |
| `site`              | no                                   | Documentation site the documents belong to, one the instance configures                               | `governance`                                                    |
| `type`              | yes                                  | `system-docs`, `component-docs`, `library-docs`, or `site-docs` for the tree of a static site         | `component-docs`                                                |
| `system`            | except for `site-docs`               | System the documents belong to; the write role is checked for it                                      | `orders`                                                        |
| `component`         | for `component-docs`                 | Component the documents belong to                                                                     | `foo-bar-scs`                                                   |
| `library`           | for `library-docs`                   | Library the documents belong to                                                                       | `orders-common-lib`                                             |
| `template`          | except for `site-docs`               | Section catalog the documents follow                                                                  | `arc42`                                                         |
| `source-format`     | yes                                  | `markdown` or `html`                                                                                  | `markdown`                                                      |
| `location`          | for `source-format=html`             | Section the documents are embedded in                                                                 | `6-runtime-view`                                                |
| `topic`             | for `source-format=html`             | Slug identifying the documents within their section                                                   | `spring-rest-docs`                                              |
| `label`             | for `source-format=html`             | Menu label of the documents                                                                           | `Spring REST Docs`                                              |
| `source-repository` | yes                                  | Repository the documents came from                                                                    | `ssh://git@bitbucket.example.ch/orders/foo-bar-scs.git`         |
| `source-revision`   | yes                                  | Commit the documents were built from                                                                  | `9a1c2f8`                                                       |
| `source-ref`        | yes                                  | Branch or tag that was built                                                                          | `main`                                                          |
| `source-timestamp`  | yes                                  | Timestamp of that commit, ISO-8601                                                                    | `2026-08-21T09:12:00+02:00`                                     |
| `version`           | for `component-docs`, `library-docs` | Version of the component or library                                                                   | `1.4.0`                                                         |
| `build-url`         | no                                   | Build that uploaded the documents                                                                     | `https://github.com/orders/foo-bar-scs/actions/runs/1234567890` |
| `generated-at`      | no                                   | When the documents were generated, ISO-8601                                                           | `2026-08-21T09:15:00+02:00`                                     |
| `sidebar-position`  | no, for `source-format=html` only    | Where the microsite goes among the items of its chapter that name no reference of their own           | `2.5`                                                           |
| `sidebar-after`     | no, for `source-format=html` only    | The item of its chapter the microsite stands directly after; at most one of this and `sidebar-before` | `database-schema`                                               |
| `sidebar-before`    | no, for `source-format=html` only    | The item of its chapter the microsite stands directly before; at most one of this and `sidebar-after` | `rest-api`                                                      |

The doc service will host more than one documentation site. An upload without a `site` targets the default site,
which is what a repository that does not care about sites sends.

**A `site` the instance does not configure is rejected** (`UNKNOWN_SITE`, and the reason names the sites that do
exist). Which sites there are is configuration, not something the service works out from what has
been uploaded - so a typo is answered rather than stored and published nowhere.

**A static site's tree is uploaded for the site itself**, as `type=site-docs&site=<id>`: it names no `system`,
`component`, `library` or `template`, its `source-format` is `markdown`, and its role is granted for the site -
see [Uploads](uploads.md#a-static-sites-tree) and [Security](security.md#a-static-site-is-uploaded-for-the-site).
Only a site whose `content` is `static-site` takes it, and such a site takes nothing else.

```bash
curl --fail-with-body -X PUT \
  "https://doc.example.ch/api/uploads/docs/$(uuidgen)?site=handbook&type=site-docs&source-format=markdown\
&source-repository=ssh://git@bitbucket.example.ch/handbook/handbook.git&source-revision=9a1c2f8\
&source-ref=main&source-timestamp=2026-08-21T09:12:00%2B02:00" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/zip" --data-binary @handbook.zip
```

`component` and `library` name the owner of the documents and belong to their type: a `system-docs` upload names
neither, a `component-docs` upload names a component, a `library-docs` upload a library. `system`, `component`,
`library`, `site`, `template`, `location` and `topic` are slugs - lower case letters, digits and single hyphens.

### The result

A request that stored a bundle **created** the upload and is answered with `201`; a request repeating an upload
that was already stored changed nothing and is answered with `200`. The body is the same, and it is the same body
in both cases - the result of the attempt whose bundle lies in the storage.

```json
{
  "uploadId": "8f1c9a2e-6a1a-4a5f-9a5e-2b0f9a3c1d77",
  "id": 42,
  "state": "PENDING",
  "sizeInBytes": 184320,
  "receivedAt": "2026-08-24T07:12:00.123Z"
}
```

`id` is the identifier the doc service gave the upload, and the path its bundle is stored under - a build log
naming it is enough to find the bundle again. `PENDING` means the set is **current** and waiting to be
published: a build was asked for, and the pages appear when it runs. The states are described in
[Uploads](uploads.md#the-state-of-an-upload), and what the set becomes in
[The documentation a team writes](custom-documentation.md).

## Reading the state of an upload

```
GET /api/uploads/docs/{uploadId}?system=orders
Authorization: Bearer ...
```

Answers what became of an upload - after a retry, or after an answer that never arrived. The `system` parameter
names the system the upload belongs to and is what the write role is checked against; an upload of another system
is answered with `404`. A static site's tree is read with `?site=<id>` and no `system`, and its site-level role
is checked for that site.

```json
{
  "uploadId": "8f1c9a2e-6a1a-4a5f-9a5e-2b0f9a3c1d77",
  "id": 42,
  "state": "PENDING",
  "type": "component-docs",
  "system": "orders",
  "component": "foo-bar-scs",
  "template": "arc42",
  "sizeInBytes": 184320,
  "attempt": 1,
  "receivedAt": "2026-08-24T07:12:00.123Z",
  "completedAt": "2026-08-24T07:12:03.456Z"
}
```

### Examples

Markdown documentation of a component:

```bash
curl -X PUT "https://docs.example.ch/api/uploads/docs/$(uuidgen)?type=component-docs&system=orders\
&component=foo-bar-scs&template=arc42&source-format=markdown&version=1.4.0\
&source-repository=ssh://git@bitbucket.example.ch/orders/foo-bar-scs.git&source-revision=9a1c2f8&source-ref=main\
&source-timestamp=2026-08-21T09:12:00%2B02:00" \
     -H "Authorization: Bearer $TOKEN" \
     -H "Content-Type: application/zip" \
     --data-binary @docs.zip
```

HTML documentation a build generated, embedded into a section of the template:

```bash
curl -X PUT "https://docs.example.ch/api/uploads/docs/$(uuidgen)?type=component-docs&system=orders\
&component=foo-bar-scs&template=arc42&source-format=html&location=6-runtime-view&topic=spring-rest-docs\
&label=Spring+REST+Docs&version=1.4.0\
&source-repository=ssh://git@bitbucket.example.ch/orders/foo-bar-scs.git&source-revision=9a1c2f8&source-ref=main\
&source-timestamp=2026-08-21T09:12:00%2B02:00" \
     -H "Authorization: Bearer $TOKEN" \
     -H "Content-Type: application/zip" \
     --data-binary @docs.zip
```

### Responses

| Status | Meaning                                                                                          |
|--------|--------------------------------------------------------------------------------------------------|
| `201`  | The bundle was stored                                                                            |
| `200`  | The upload had already been stored under the same upload id; nothing was changed                 |
| `400`  | The parameters do not describe a documentation set, or the body is not as long as announced      |
| `401`  | No or invalid token                                                                              |
| `403`  | The token does not grant the write role for the given system                                     |
| `404`  | No such upload of that system (`GET`)                                                            |
| `409`  | Another attempt of this upload is being received, or the upload id belongs to a different upload |
| `411`  | The upload does not announce its size in `Content-Length`                                        |
| `413`  | The bundle is larger than the accepted size                                                      |
| `415`  | The body is not a ZIP archive                                                                    |
| `500`  | The bundle could not be stored; the upload is recorded as failed and can be retried              |

A rejected upload answers with an RFC 9457 problem document that names the reason in its `code` member, so a
workflow can tell a misconfigured upload from a failing service:

```json
{
  "type": "https://jeap.admin.ch/problems/docs/invalid-upload",
  "title": "The upload does not describe a documentation set",
  "status": 400,
  "detail": "The parameter 'version' is required for component documentation.",
  "code": "MISSING_PARAMETER"
}
```

| Code                      | Meaning                                                                                                   |
|---------------------------|-----------------------------------------------------------------------------------------------------------|
| `MISSING_PARAMETER`       | A parameter the other parameters make mandatory is missing                                                |
| `UNKNOWN_PARAMETER`       | A parameter the service does not know was sent - most likely a typo                                       |
| `INVALID_PARAMETER_VALUE` | A parameter carries a value the service cannot use                                                        |
| `UNKNOWN_SITE`            | The `site` names a documentation site this instance does not configure; the reason names the ones it does |
| `LENGTH_REQUIRED`         | The request announces no `Content-Length`                                                                 |
| `CONTENT_LENGTH_MISMATCH` | The body is not as long as `Content-Length` announced - see the note below                                |
| `SIZE_LIMIT_EXCEEDED`     | The bundle is larger than `jeap.doc.upload.max-size`                                                      |
| `INVALID_BUNDLE`          | The bundle cannot be read as a ZIP archive at all                                                         |
| `TOO_MANY_PATHS`          | The set holds more files than its format's bound: [`max-paths`](configuration.md#uploads) for markdown, `max-microsite-paths` for HTML |
| `UNPACKS_TO_TOO_MUCH`     | The archive says its files unpack to more than `jeap.doc.custom.max-unpacked-size`                        |
| `STRUCTURE_INVALID`       | The set would not be published as it is: **422**, and the findings travel with the answer - see below     |
| `UPLOAD_IN_PROGRESS`      | Another attempt of this upload is being received; the answer carries `Retry-After`                        |
| `UPLOAD_ID_CONFLICT`      | The upload id was already used for an upload that describes something else                                |
| `STORAGE_FAILED`          | The bundle could not be stored - the upload is recorded as failed and can be retried                      |

**A set that breaks a structure rule is answered `422` with the findings**, in the same shape the
[validation endpoint](#validating-a-documentation-set) answers them - `template`, `pathsChecked`,
`allowedFolders`, `allowedExtensions`, `refusedExtensions` and one entry per misfiled file in `findings` - so a pipeline that
prints them does not have to know which of the two refused the set. **Nothing is stored for such an upload**:
the list of paths is read off the archive before the bundle is put anywhere, so there is no object, no
documentation set, and an upload a retry can take over once the set is fixed. The rules are on
[What an upload is validated against](upload-validation.md).

A body that ends before its announced length is rejected with `400`, but usually **not** with a problem document:
the servlet container notices the connection ending early and answers first. The service records the upload as
failed with `CONTENT_LENGTH_MISMATCH` either way, so what happened is visible in its state and its log. An upload
that overshoots the accepted size by a wide margin can end the same way: the rest of the request has to be read
before the `413` can be answered, and the service reads only so much of a body nobody asked for.

An unknown parameter is rejected rather than ignored: a typo in a workflow configuration must fail loudly instead
of silently publishing something else than the repository intended.

## Validating a documentation set

**Before a pipeline builds a ZIP**, it can ask whether the path tree would be accepted. Nothing is uploaded,
stored or read: the tree arrives as a list of paths, the endpoint has no side effect, and it never sees a
file's bytes.

```
POST /api/uploads/docs/validation?type=component-docs&system=orders&component=orders-intake
                                 &template=arc42&source-format=markdown
Content-Type: application/json
Authorization: Bearer ...

{ "paths": ["1-intro/goals.md", "5-building-block-view/design-notes.md"] }
```

Below `/api/uploads/docs`, because what is validated is a documentation upload - and the parameter check of
that path guards it, so a typo in a workflow configuration fails as loudly here as on the upload. The role is
the upload one, `<system-name>_%<system>_@uploads_#write`: the caller is the pipeline that is about to upload.
A static site's tree is checked with `type=site-docs&site=<id>` and the site-level role, against the rules of a
static site rather than a template's - its report names `static-site` as its template.

**The parameters are the ones the structure depends on, and no others**: `type`, `system`,
`component`/`library`, `template`, `source-format`, and `location`/`topic` for HTML - and `site`, the site the set
would be uploaded to. Where it is named, or the type is `site-docs`, the site has to take the type, exactly as on
the upload: a static site takes only its tree, every other site only the documentation of its systems, and the
other answers `400`. A system's dry run that names no site is answered without one, as before sites took uploads
of their own - an instance need not serve a default site. A static site's tree is also checked against the paths
its site answers itself. `version`,
`label`, the four `source-*` parameters, `build-url` and `generated-at` are **refused** - a path tree does not
depend on a commit hash, and an endpoint that demanded one to answer a structural question would be answering
a different one.

### The answer

**The verdict is the status line.** There is no `valid` field beside it.

`200 OK` - nothing to report:

```json
{
  "template": "arc42",
  "pathsChecked": 42,
  "pathsIgnored": 2,
  "allowedFolders": ["1-intro", "2-constraints", "…", "12-glossary"],
  "allowedExtensions": ["avif", "csv", "gif", "jpeg", "jpg", "json", "md", "pdf", "png", "svg", "txt", "webp", "yaml", "yml"],
  "refusedExtensions": [],
  "findings": [],
  "findingsOmitted": 0
}
```

`findings` and `findingsOmitted` are always there, empty and zero on a `200` - so branch on the status line and
not on whether the fields are present.

`422 Unprocessable Content` - the request was understood and its content cannot be processed. The body is the
same RFC 9457 problem document a rejected upload is answered with, served as `application/problem+json` and
carrying the report as extension members:

```json
{
  "type": "https://jeap.admin.ch/problems/docs/structure-invalid",
  "title": "The documentation structure is invalid",
  "status": 422,
  "detail": "2 problems in 42 paths.",
  "template": "arc42",
  "pathsChecked": 42,
  "pathsIgnored": 2,
  "allowedFolders": ["1-intro", "…"],
  "allowedExtensions": ["md", "…"],
  "refusedExtensions": [],
  "findings": [
    {
      "code": "UNKNOWN_CHAPTER",
      "path": "4-runtime-view/reactions.md",
      "message": "'4-runtime-view' is not a chapter of arc42. Did you mean '6-runtime-view'?"
    },
    {
      "code": "RESERVED_NAME",
      "path": "5-building-block-view/whitebox-view.md",
      "message": "'whitebox-view' is generated into 5-building-block-view by the doc service. Two documents at one URL fail the build of this part, so rename the page."
    }
  ],
  "findingsOmitted": 0
}
```

So a pipeline branches three ways: `200` publish, `422` print the findings and stop, anything else fail loudly
because the endpoint or the token is wrong. The `200` is `application/json` and the `422` is
`application/problem+json`; an `Accept` of either is answered rather than refused.

| | |
| --- | --- |
| **Every finding, up to a cap** | Ordered so that two runs of one tree print the same list. At most [`max-findings`](configuration.md#uploads) (default 50); `findingsOmitted` says how many were left out, because a truncated list that does not say so is a lie |
| **What is allowed is said once** | `allowedFolders` and `allowedExtensions` come from the template, so a workflow prints them at the end instead of the service repeating twelve folders in every message. **For an HTML upload the two are the other way round**: it follows no template, so `allowedExtensions` is empty and `refusedExtensions` carries what a microsite may not hold |
| **`pathsIgnored`** | The files a ZIP carries that nobody wrote - `.DS_Store` and its kind - are dropped before any rule runs, and counted rather than hidden |
| **`path` is absent for a set-level finding** | An unknown template, an empty tree, a missing entry point. A workflow prints those first |

**The rules themselves, per template, are on
[What an upload is validated against](upload-validation.md)** - and the finding codes with them.

### When the request itself is wrong

| Situation | Status | `code` |
| --------- | ------ | ------ |
| A required parameter is missing | 400 | `MISSING_PARAMETER` |
| A parameter this endpoint does not accept | 400 | `UNKNOWN_PARAMETER` |
| A value that is not a slug, or a `type`/`source-format` that is not a known one | 400 | `INVALID_PARAMETER_VALUE` |
| A body that is not a readable list of paths - malformed JSON, no body, a `paths` that is not a list | 400 | `INVALID_PARAMETER_VALUE` |
| A body larger than a list of that format's paths could be | 413 | `SIZE_LIMIT_EXCEEDED` - refused on its announced length **before the body is read**, and cut at the same limit **while it is read**, so a request that announces no length is bounded too |
| More paths than the format's bound - [`max-paths`](configuration.md#uploads), or `max-microsite-paths` for HTML | 413 | `TOO_MANY_PATHS` - counted while the list is read, so the request is refused at the path after the cap |
| No token, or the role for another system | 401 / 403 | the security chain's own answer |

A rejection here is **not** counted as a rejected upload: `jeap.doc.upload.rejected` is about uploads, and a
validation never uploaded anything.

## Administering the documentation sites

Everything below `/api/sites` is operational: it asks for a site to be published, and it reports what the
documentation generator has been doing. The two are separate roles - `<system-name>_@sites_#admin` for the ask,
`<system-name>_@sites_#read` for the reading - and neither of them is the upload role, because a build
regenerates the documentation of every system on the site. See [Security](security.md).

A `{site}` this instance does not configure is answered with `404` on every one of them, and the detail names the
sites it does configure.

### Asking for a site to be published

```
POST /api/sites/{site}/builds
Authorization: Bearer ...
```

```json
{
  "site": "default",
  "partsRequested": 51,
  "picksUpWithinSeconds": 30
}
```

**There is no `force` parameter.** This endpoint forces by definition: what it asks for is not skipped by the
content digest, which is the whole reason it exists.

**A site is published as several builds, one per part** - see
[Generating the documentation](generation.md). This asks for every one of them, whether its content has moved
or not, which is what to use after changing the site template: the content of a part is then the same, so
nothing else would ask for a build. Nothing runs on the request; the builds are picked up within
`jeap.doc.build.poll-interval`, which is what `picksUpWithinSeconds` says.

`partsRequested` is how many parts were asked for - every part of the site, and `0` only for a site with no
parts at all.

### Asking for one part to be published

```
POST /api/sites/{site}/parts/{part}/builds
Authorization: Bearer ...
```

```json
{
  "site": "default",
  "part": "system-orders",
  "requested": true,
  "trigger": "MANUAL",
  "pendingSince": "2026-08-28T09:12:03Z",
  "picksUpWithinSeconds": 30
}
```

**Asking is not building.** The request is answered with `202` and the build happens afterwards: what the
endpoint leaves behind is the same collapsing request an upload and the import leave.

`requested` is `false` when a build of that part was already pending: the ask joined it, the answer is still
`202` because the build the caller wants is going to happen, and `pendingSince` and `trigger` then describe the
*earlier* request - which is the honest answer to when it will be built. Both are absent once an instance has
claimed the request, which means the build has already started. A part somebody asked for is built whether its
content moved or not.

### Reading the parts

```
GET /api/sites/{site}/parts
```

```json
[
  {
    "part": "shell",
    "documents": "the site itself",
    "routePrefixes": [],
    "environments": ["dev", "ref", "abn", "prod"],
    "publishedAt": "2026-09-04T05:06:11Z",
    "ageSeconds": 3600,
    "contentDigest": "6f1c…",
    "owedABuild": false
  },
  {
    "part": "system-orders",
    "documents": "the system orders",
    "routePrefixes": ["/dev/systems/orders/", "/systems/orders/"],
    "environments": ["dev", "ref", "abn", "prod"],
    "publishedAt": "2026-09-03T14:22:08Z",
    "ageSeconds": 60000,
    "contentDigest": "a12b…",
    "owedABuild": true
  }
]
```

What the site is published as: the shell, which carries the site's own pages and whatever no other part claims,
and one part per system - and on a [deployment site](deployment-site.md#its-parts) one per Jira project too. `routePrefixes` is what each of them answers for, and `contentDigest` is what its
content hashed to - a build of that part publishes nothing unless its own content hashes to something else.

**`ageSeconds` is the number to read.** A part nobody has rebuilt for a week either has not changed for a week
or has stopped being built, and the two are told apart by whether the other parts of the site are younger.

```
GET /api/sites/{site}/parts/{part}/builds?limit=20
```

is the build history of one part, in the shape [the builds](#reading-the-builds) answer with.

### Removing a part the site no longer has

```
DELETE /api/sites/{site}/parts/{part}
```

Removes what a part the site no longer has is still publishing: its objects and its build records. Answers `204`
with no body.

A part exists because the site's partition says so, and on the system axis that is read from the architecture
model - on a deployment site from the systems and Jira projects indexes of the import - so a decommissioned system takes its part with it, and nothing else follows on its own. No build is
asked for, none runs, and the site would go on serving that system's pages while its index no longer lists them.
The nightly clean-up removes such a part after `jeap.doc.build.departed-part-retention`; this is how to have it
happen today.

| Answer | When                                                                       |
|--------|----------------------------------------------------------------------------|
| `204`  | It is gone - the objects and the records both                              |
| `409`  | **The site still has that part**, so it is not removed                      |
| `404`  | No such site, or nothing was ever published or recorded for that part      |
| `503`  | Nothing was removed and the ask can be repeated: the objects could not be deleted, a build is holding the part, or it was published again in between |

The `409` is the point of the endpoint rather than an edge of it: only a part the partition no longer produces
can be removed, so a mistyped part cannot take a live system's documentation off the site. To remove a system's
documentation deliberately, take the system out of the architecture repository first.

The `503` **keeps the build records**, and deliberately: they are the only thing that names the objects a part
published, so forgetting them after a failed deletion would leave those objects in the bucket with nothing left
to find them by - and nothing under the published sites expires by age. Ask again.

### Reading the state of the sites

```
GET /api/sites          # an array of the object below, one per configured site
GET /api/sites/{site}   # one of them
```

```json
{
  "site": "default",
  "title": "jEAP Documentation",
  "publishOnUpload": true,
  "perEnvironment": true,
  "environments": ["dev", "ref", "abn", "prod"],
  "pending": { "since": "2026-08-28T09:12:03Z", "trigger": "MANUAL" },
  "running": [],
  "published": { "id": 4710, "state": "SUCCEEDED", "finishedAt": "2026-08-28T03:06:11Z", "pageCount": 412 },
  "lastBuild": { "id": 4711, "state": "FAILED", "finishedAt": "2026-08-28T09:13:41Z" }
}
```

It answers *why is this site not updating* without a log search, which is what it is for: what the site is
configured to do is on it next to what has actually happened. There is no publication schedule any more - a
site is published when its architecture model is imported and when something is uploaded to it, and a site with
`publishOnUpload` false that no import feeds is behaving exactly as configured. A site without environments
says `perEnvironment` false and lists no `environments`.

The three build objects on it - `published`, `running` and `lastBuild` - are the same record
[the build history](#reading-the-builds) answers with, trimmed above only to keep the example readable: they
carry the instance that ran the build, its object prefix and the reason it failed as well.

**`published` is the shell part's publication**, not the site's: a site is published as several builds and no
one of them is *the* published one. The shell answers for the site's own pages, so its build is what says the
site is being served at all - and a site whose shell publishes while its fifty-one system parts all fail reads
healthy here. [`/parts`](#reading-the-parts) is what says how the rest of it stands.

`lastBuild` is the newest build of any part, whatever became of it - and on a site nobody changes that is
normally a `SKIPPED` row, because a part whose content has not moved is not generated. So `published` and
`lastBuild` disagreeing is the ordinary case rather than a signal; what says builds are failing is the failure
alarm, and what says nothing is going through the parts at all is
`jeap.doc.build.last.check.age` - see [Observability](observability.md).

`pending` is `null` when nothing is owed and otherwise the **oldest** of the site's pending requests, which is
what says how long anything has been waiting. `running` is empty unless a build is happening right now; it is a
list because several parts build at once, and because an instance that lost its lock lease carries on building
until another one abandons it.

### Reading the builds

```
GET /api/sites/{site}/builds?limit=20
GET /api/sites/{site}/builds/{buildId}
```

The runs of the generator for that site - **every part of it** - newest first, in every state. `limit` defaults
to 20 and is brought into `1..100` rather than refused. Each build carries the `part` it produced, what it was
asked for by, what became of it, when it started and finished, how long it took, how much of that was
Docusaurus, the instance that ran it, what it published and how large that is, the `contentDigest` of what it
wrote - and `failureReason` when something went wrong.

A build in state `SKIPPED` published nothing and nothing is wrong with it: its part's content turned out to be
exactly what is already being served, so the site generator was never started. `contentDigest` is what that
comparison is made on: two builds of one part with the same digest wrote the same pages.

It carries **no memory number**. It used to: the kernel's high-water mark, reset around each build, which was
only that build's own while one build ran at a time. Several parts now build at once and each of them reset
what the others had accumulated, so the field said *exact* about a number that was not. What the container does
is `jeap.doc.container.memory.used` over whatever window is wanted - see
[Observability](observability.md#the-memory-of-the-container).

The build identifier comes from one sequence shared by every site, and a build is read by its site *and* its
identifier: the URL of one site never answers with a build of another.

## Asking for the architecture repository to be imported

Everything below `/api/architecture` is about the imports. It has its own root rather than a place under
`/api/sites` because **an import belongs to an environment and not to a site**: one doc service reads an
architecture repository per stage, and every site carrying that environment is generated from the same import.
The roles are the site ones - `<system-name>_@sites_#admin` to ask, `<system-name>_@sites_#read` to read -
because what an import is for is the documentation those sites publish.

**Why an operator needs this.** The model is imported on a schedule and a build reads what was stored, calling
the architecture repository not at all. So a correction made in the architecture repository is invisible to the
documentation until the next import - and forcing a publication does not help, because the build would publish
the same stored model again. Before this endpoint the only way to bring a correction forward was to restart an
instance and let the startup catch-up run.

```
POST /api/architecture/imports                             # every configured environment
POST /api/architecture/environments/{environment}/imports  # one of them
Authorization: Bearer ...
```

```json
{
  "environments": ["dev", "ref", "abn", "prod"],
  "alreadyAskedFor": [],
  "refused": [],
  "durable": false
}
```

Answered with `202`. **Nothing runs on the request**: the ask goes onto the same single-threaded executor the
schedule and the startup catch-up use, and the request thread is back within a millisecond. An import takes
minutes, and two at once would fetch two landscapes into a heap sized for one.

**The three lists say what became of each environment.** `environments` will be imported. `alreadyAskedFor`
were already on the queue and had not started reading, so the ask joined that import instead of putting the
same fetch behind it. `refused` were not queued at all - the queue is full, or the instance that answered is
stopping - and the answer is `429` where that is every environment asked for, because telling an operator
`202` for something that will not run is a lie about the one thing they are waiting for.

An environment whose import is **running** is in `environments`: it is imported once more when that run ends.
The run may already have read what the ask is about, which is exactly the case this endpoint exists for.

An import asked for here runs every step, also one another instance ran a moment ago, and when it stored
anything it asks for every part of every site documenting the environment - unlike a scheduled round, which
asks for the systems that moved. See [the architecture import](architecture-import.md#what-a-round-asks-to-be-built).

**`durable` is always `false`, and it is in the answer rather than left to be assumed.** Unlike a build
request, which is a row in the database, the import queue is the instance's own: an ask is lost if that
instance stops before it runs. Nothing is broken by that - the schedule imports the environment anyway at its
next occurrence - but it is the reason an ask is not a promise.

An `{environment}` this instance reads no architecture repository for is answered with `404`, and an instance
that reads none at all answers `404` on both. The typo is the likely reason for asking twice, and importing an
environment nobody reads would take a lock and log a failure instead of saying so.

### Reading what the imports have been doing

```
GET /api/architecture/environments
```

```json
[
  {
    "environment": "prod",
    "sourceUrl": "https://archrepo.example.ch/archrepo",
    "imports": [
      {
        "kind": "MODEL",
        "itemCount": 52,
        "complete": true,
        "lastAttemptAt": "2026-09-07T18:45:26Z",
        "lastSuccessAt": "2026-09-07T18:45:31Z",
        "lastOutcome": "IMPORTED",
        "failureReason": null
      }
    ]
  }
]
```

One entry per configured environment, and within it one per kind - the model first, because it decides which
systems and components exist and therefore which artifacts are orphans. `lastOutcome` is not derivable from the
two timestamps: a run that stopped at its deadline stored what it had reached and is neither a success nor a
failure. `complete` is why the next run does or does not trust the index tag it was given - see
[Importing the architecture model](architecture-import.md).

## Reporting a completed governance scoring run

```
POST /api/governance/webhook
Authorization: Bearer ...
Content-Type: application/json

{
  "eventId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "scoredAt": "2026-11-03T10:47:00Z"
}
```

Answered `202` **before the import that follows has even started**: it is handed to the same
single-threaded executor the schedule uses and runs on its own thread, not on the request. `eventId`
identifies the scoring run; a repeated delivery of it is ignored, unless the first one reached an instance that
was stopping and could not take it. `scoredAt` is not otherwise read - the
import that follows reads the Governance Service's current state rather than this one run's worth of it.

**An import already running absorbs the call** rather than starting a second one beside it: the two merge the
way two build triggers do, and the call leads to exactly one further import. When the call reaches an instance
while another instance is importing, it is tried again every 30 seconds until this instance gets to import. A
missing or blank `eventId` answers `400`.

This is the only thing an instance has to configure to receive it: the role, and the Governance Service's
client holding it - see [Security](security.md#the-governance-webhook). What happens on this side of the call
is in [Importing the Governance Service](governance-import.md).

## Reporting a deployment

```
POST /api/deployment-log/webhook
Authorization: Bearer ...
Content-Type: application/json

{
  "eventId": "6c1e2f0a-1b7d-4e43-9f55-0c8d1a2b3c4d",
  "type": "deployment-finished",
  "occurredAt": "2026-10-20T16:17:00+02:00",
  "deployment": {"externalId": "orders-api-PROD-41", "etag": "\"sha256:9b1f…\"", "day": "2026-10-20"},
  "system": "orders",
  "component": "orders-api",
  "environment": "PROD",
  "jiraIssueKeys": ["SHOP-1"],
  "currentStateChanged": true
}
```

The Deployment Log Service calls this when a deployment or undeployment starts (`deployment-started`,
`undeployment-started`) and when it finishes (`deployment-finished`). It is answered `202` **before anything is
read**: what the call names is handed to the import and read on its own thread.

What the call names decides what is read: the deployment, the version flows of `system`, its current state when
`currentStateChanged` is true, and - for a finished deployment - the issues of the Jira projects of
`jiraIssueKeys`. `day` is the day the deployment started on, as an ISO date. `occurredAt`, `component` and
`environment` are not otherwise read.

A repeated `eventId` on the same instance is ignored for a day, including concurrent deliveries.
A call that names no deployment, day or system, has a control character in its deployment or system name,
or has an unknown `type` is still answered `202` and leads to a full import. A missing or blank `eventId` answers
`400`. The role carries no tenant - see [Security](security.md#the-deployment-log-webhook). What happens on this
side of the call is in [Importing the Deployment Log Service](deployment-log-import.md).

## The deployment-log imports

```
GET /api/deployment-log/imports
```

```json
{
  "configured": true,
  "imports": [
    {"run": "SCOPED", "deploymentCount": 412310, "lastAttemptAt": "2026-12-10T08:31:02Z",
     "lastSuccessAt": "2026-12-10T08:31:02Z", "lastOutcome": "CHANGED", "failureReason": null},
    {"run": "HOURLY", "deploymentCount": 412310, "lastAttemptAt": "2026-12-10T08:15:40Z",
     "lastSuccessAt": "2026-12-10T08:15:40Z", "lastOutcome": "UNCHANGED", "failureReason": null},
    {"run": "FULL", "deploymentCount": 412107, "lastAttemptAt": "2026-12-10T02:41:12Z",
     "lastSuccessAt": "2026-12-10T02:41:12Z", "lastOutcome": "PARTIAL",
     "failureReason": "the day 2026-10-20: it is larger than the 16MB this service reads"}
  ]
}
```

One entry per run, whether it has happened or not; `lastOutcome` is `null` for a run that never has.
Hourly and full runs count stored deployments when they end. A scoped run reuses the latest scheduled
count, or zero if there has been no scheduled sample. A `PARTIAL` run that only skipped items advances
`lastSuccessAt`; a run with a failed step does not. `configured` is false when no Deployment Log Service is configured.

`POST /api/deployment-log/imports` asks this instance for a full import and answers `202` at once; it runs in
the background like the nightly one. `404` where no Deployment Log Service is configured, `503` while the
instance is stopping.

## Everything outside /api is the documentation

The doc service is a web server as well as an API: every path that is not the API, the actuator, the OpenAPI
description or the Swagger UI serves the generated documentation site, to anyone who can reach the service. See
[Generating the documentation](generation.md).

## The API the pages read: /ui-api

What a page of a site reads in the reader's browser is below `/ui-api` - a root of its own beside `/api`, not
below it. `/api` is called by pipelines and services and always needs a bearer token; a page has none to send.
So `/ui-api` is **open and read-only**: `GET` and `HEAD` are answered without a token, and every other method is
refused. Nothing below it answers what the open sites would not show.

| Resource                                                                                 | What it answers                                                                                                                                                                                      |
|------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `GET /ui-api/sites/{site}/live-status`                                                   | When each environment of the site last read its architecture repository, whether the import is behind, and when each schedule fires next. Never cached (`no-store`); `404` for a site not configured |
| `GET /ui-api/service`                                                                    | The version of the doc service that is running, which the footer of every page names - see below                                                                                                     |
| `GET /ui-api/excerpts/governance/systems?system={system}`                                | The governance excerpt of a system, which its architecture pages show - see below                                                                                                                    |
| `GET /ui-api/excerpts/deployments?component={component}`                                 | The deployment excerpt of components, which their system's and their own architecture pages show - see below                                                                                         |
| `GET /ui-api/deployment-log/deployments?externalId={externalId}`                         | One deployment of the Deployment Log Service, which the details page of a deployment shows - see below                                                                                               |
| `GET /ui-api/deployment-log/stages?environment={environment}`                            | The recent deployments of all systems on one environment, which a stage page of the deployment site shows - see below                                                                                |
| `GET /ui-api/architecture/component-sightings?environment={environment}&system={system}` | When the components of a system were last seen, which their architecture pages show - see below                                                                                                      |

The live status is answered whether or not the site has been published, so a site that has never been generated
still reports why. The About page fetches it, because those statements would freeze into a page that is not
rebuilt. What it may carry is the same decision as for that page; the administration API above is where a
failure reason and the upstream URL stay.

### The governance excerpt

`GET /ui-api/excerpts/governance/systems?system={system}` is what a system's and a component's architecture
page show of the system's governance scores. `system` is the system's name in the architecture model, matched
against the governance data's names exactly and, failing that, ignoring case. It is a query parameter, as
everywhere else in the API, because a name may hold characters a path segment cannot carry. It is answered from the governance data
the [governance import](governance-import.md) stored, **never from the Governance Service** - a page asks on
every view, and must not depend on another service being up.

```json
{
  "system": "Inspecziun",
  "link": "/docs/site/governance/systems/inspecziun/",
  "rulesOverview": "/docs/site/governance/rules/",
  "scoredAt": "2026-10-22T08:45:21+02:00",
  "score": 86, "trend": "STABLE",
  "history": [{"day": "2026-10-09", "score": 92}, {"day": "2026-10-22", "score": 86}],
  "components": [
    {
      "name": "inspecziun-borderpanel-scs",
      "link": "/docs/site/governance/systems/inspecziun/inspecziun-borderpanel-scs/",
      "score": 78, "trend": "STABLE",
      "history": [{"day": "2026-10-09", "score": 86}, {"day": "2026-10-22", "score": 78}],
      "compliant": 12, "pausedOrDisabled": 0,
      "failingRules": [
        {"ruleId": "component-consumes-signedmessages", "label": "Component Consumes Signed Messages",
         "comment": "Signature is not enforced for consumption", "details": [],
         "since": "2026-10-22T06:45:00+02:00", "link": "/docs/site/governance/rules/component-consumes-signedmessages/"}
      ]
    }
  ]
}
```

- `history` is the last 14 days of the score history, oldest first.
- A failing rule is one in the state `FAIL`, in the order the governance data lists them. `compliant` counts
  `OK`, `pausedOrDisabled` counts `PAUSED` and `DISABLED`; `UNKNOWN` is counted nowhere. `comment` is the first
  line of the rule's result and `details` its further lines.
- Times carry the offset of this service's time zone, as every time on a generated page does.
- Links are paths including the context path, into the site with `content: governance` - the one
  `jeap.doc.governance.excerpts.site` names where there are several - and are `null` where that site has no
  such page: the same slugs and the same collisions as the site itself.
- A weak `ETag` over the body, `Cache-Control: no-cache`, and `304` for a matching `If-None-Match`. Weak, like
  the files of the sites: a strong tag would stop the response from being compressed, and revalidation works the
  same either way. The tag is computed over the answer, so a `304` saves the transfer and not the reading of the
  stored governance data.
- `204` without a body where no site has `content: governance`, nothing has been imported yet, or the system is
  not scored or not named, and a page shows no excerpt then. Not a `404`: every generated page asks, on every instance, and a
  browser reports each `404` of a fetch as a resource that failed to load - nothing being scored is not an error.

There is one resource per system and none per component: a component page reads its system's answer and shows
its own entry, so all pages of a system share one entity tag and one cache entry.

### The deployment excerpt

`GET /ui-api/excerpts/deployments?component={component}&component={component}` is what a system's and a
component's architecture page show of the components' deployments. Each `component` is a component's name in
the architecture model, matched against the deployment log's names exactly and, failing that, ignoring case. A
system page names its components in one request, at most 100, and in one request per 100 where it has more. The
system is never matched: the Deployment Log Service may file a component under a system named otherwise than in
the architecture model. It
is answered from what the [deployment-log import](deployment-log-import.md) stored, **never from the Deployment
Log Service**.

```json
{
  "components": [
    {
      "name": "orders-api",
      "system": {"name": "orders", "link": "/docs/site/deployments/systems/orders/"},
      "link": "/docs/site/deployments/systems/orders/components/orders-api/",
      "current": [
        {"environment": "PROD", "version": "1.2.0-20261010082636", "deployedAt": "2026-10-13T11:29:29+02:00",
         "state": "SUCCESS", "details": "/docs/site/deployments/deployment/?id=orders-api-PROD-7"}
      ],
      "lastDeployments": [
        {"environment": "REF", "version": "1.3.0-20261022084313", "startedAt": "2026-10-22T10:28:14+02:00",
         "state": "STARTED", "undeployment": false,
         "details": "/docs/site/deployments/deployment/?id=orders-api-REF-9"}
      ]
    }
  ]
}
```

- `components` holds every requested component the deployment log's systems index lists and that ran
  somewhere, sorted by name. Unknown components are left out.
- `system` is the system the deployment log files the component under.
- `current` is the version on each environment the component runs on, in staging order, with the deployment
  that put it there: its start as `deployedAt`, its state and its details page. `environment` is the deployment
  log's name for it; a page matches it to its own environments ignoring case. Where that deployment is not
  stored here, `state` and `details` are `null`: its details would not open.
- `lastDeployments` are the component's five latest deployments and undeployments by start time, in every
  state, the newest first, whatever their age - of the component in its `system`: two systems may each have a
  component of the same name.
- Times carry the offset of this service's time zone, as for the governance excerpt.
- Links are paths including the context path, into the site with `content: deployment-log` - the one
  `jeap.doc.deploymentlog.excerpts.site` names where there are several. They lead to the pages of **the newest
  publication of each part of that site**, and are `null` where no published part has such a page. Before a
  part of that site is first published, every link is `null`, the details pages included - also where another
  site was published.
- A weak `ETag` over the body, `Cache-Control: no-cache`, and `304` for a matching `If-None-Match`, as above.
- `204` without a body where no site shows the deployment log, nothing has been imported yet, or the
  deployment log knows none of the components - for the same reason as the governance excerpt's `204`.
- `400` with a problem document without a `component`, or with more than 100. A page never sends either.

### The details of a deployment

`GET /ui-api/deployment-log/deployments?externalId={externalId}` is what the details page of a deployment
shows. `externalId` is the identifier the Deployment Log Service gave the deployment, matched exactly. It is a
query parameter for the same reason as `system` above. It is answered from the deployments the
[deployment-log import](deployment-log-import.md) stored, **never from the Deployment Log Service**, so a
deployment the import stored is answered at once, without a site being rebuilt.

```json
{
  "deployment": {
    "externalId": "orders-api-PROD-41", "kind": "DEPLOYMENT", "state": "SUCCESS", "message": null,
    "startedAt": "2026-10-20T14:12:00Z", "endedAt": "2026-10-20T14:15:05Z", "startedBy": "pipeline",
    "system": "orders", "component": "orders-api", "environment": "PROD", "sequence": "NEW",
    "deploymentTypes": ["CODE"],
    "version": {"name": "1.2.0", "versionControlUrl": "https://git.example.com/orders/commit/1",
                "deploymentUnit": {"type": "DOCKER_IMAGE", "coordinates": "orders-api:1.2.0",
                                   "artifactRepositoryUrl": "https://registry.example.com/orders-api"}},
    "target": {"type": "AWS", "url": "https://console.example.com", "details": "cluster: orders"},
    "remedyChange": {"id": "CHG-7", "url": "https://changes.example.com/CHG-7"},
    "links": [{"label": "Pipeline run", "url": "https://ci.example.com/run/7"}],
    "buildJobLinks": [{"label": "Build", "url": "https://ci.example.com/build/42"}],
    "properties": {"region": "north"},
    "changelog": {"comment": null, "comparedToVersion": "1.1.0",
                  "jiraIssues": [{"key": "ORD-12", "url": "https://jira.example.com/browse/ORD-12"}]}
  },
  "links": {"system": "systems/orders/", "component": "systems/orders/components/orders-api/",
            "jiraIssuePages": {"ORD-12": "changes/ord/ord-12/"}}
}
```

- `deployment` holds the fields the deployment pages of the Deployment Log Service showed in Confluence, and
  no others. The staging type, the target stages, the commit time and the references are not included, and
  neither is a field the Deployment Log Service adds later: the response is built from a fixed list of fields,
  not from the stored payload. A field without a value is `null`, or empty for a list or the properties. Times
  are in UTC. `changelog` is `null` where the deployment has none.
- `links` are the pages of the [deployment site](deployment-site.md) the details link to: the system's
  overview, the component's page and the view of each Jira issue of the changelog. Each is set only where the
  site has that page. They lead to the pages of the **newest publication of each part** of the deployment
  site: the build of a part stores which pages it wrote once the part is published, and the read API only looks
  them up. A deployment stored after a part's publication links to the pages that publication has - its system
  and component where the site already shows them, and no issue view the next build only writes. A part that is
  not published yet adds no links, and a part that leaves the site takes its links along. **The links are
  optional**: before the site is first published, or where they cannot be read, the deployment is answered with
  empty `links`. A path is
  **relative to the site's root**, without a leading slash, so that the page resolves it against the base URL
  of the site it is on.
- A weak `ETag` over the whole body, the links included, `Cache-Control: no-cache`, and `304` for a matching
  `If-None-Match` - weak for the reason given above. A link that moves changes the tag.
- `404` with a problem document and `Cache-Control: no-store` where no deployment of the identifier is stored,
  or no identifier is named - and **where no site shows the deployment log**, whatever is stored. Nothing below
  `/ui-api` answers what the open sites would not show: on an instance without a site of
  `content: deployment-log`, every deployment is answered with `404`.

### The deployments of a stage

`GET /ui-api/deployment-log/stages?environment={environment}` is what a stage page of the
[deployment site](deployment-site.md#its-pages) shows: the newest deployments of all systems on one environment.
`environment` is the environment's name as the Deployment Log Service lists it, matched ignoring case. It is
answered from the deployments the [deployment-log import](deployment-log-import.md) stored, **never from the
Deployment Log Service**. The list is read rather than written into the page because every deployment changes it:
a page that carried it was generated again for every deployment, and with it the shell of the site.

```json
{
  "environment": "PROD", "total": 120,
  "deployments": [
    {"externalId": "orders-api-PROD-41", "undeployment": false, "state": "SUCCESS",
     "startedAt": "2026-10-20T14:12:00Z", "endedAt": "2026-10-20T14:15:05Z", "startedBy": "pipeline",
     "system": "orders", "component": "orders-api", "deploymentTypes": ["CODE"], "version": "2.4.0",
     "links": {"system": "systems/orders/", "component": "systems/orders/components/orders-api/"}}
  ]
}
```

- `deployments` are the newest ones within `presentation.overview.max-age`, at most
  `presentation.overview.max-rows`, as the generated list had them - see
  [Configuration](configuration.md#the-deployment-site). `total` is how many the period has. Times are in UTC.
- `links` are the pages of the site the deployment's system and component have, as for the details above:
  those of the newest publication of each part, relative to the site's root, and `null` where the site has none.
  The page links each deployment to its details itself.
- A weak `ETag` over the whole body, `Cache-Control: no-cache`, and `304` for a matching `If-None-Match`.
- `204` without a body where no site shows the deployment log, or the Deployment Log Service lists no environment
  of the name. `400` with a problem document without an `environment`. A page never sends that.

### The doc service

`GET /ui-api/service` answers the version of the doc service that is running, which the footer of every page
adds after the sentence the build wrote: `{"version": "8.3.0"}`, or `null` where it cannot be read. It is read
rather than written into the pages so that a release changes no page - see
[what a release rebuilds](generation.md#what-a-release-rebuilds). The version does not change while an instance
runs, so the answer carries `Cache-Control: max-age=300` and a weak `ETag`, and a browser asks again at most every
five minutes. After a deployment, the footers name the new version within that time.

### When the components were last seen

`GET /ui-api/architecture/component-sightings?environment={environment}&system={system}` is what a
component's architecture pages show of when an importer of the architecture repository last saw it, and whether
that is so long ago that the page warns. `environment` is the id of the environment tree the page is in, and
`system` is the system's name in the architecture model, matched ignoring case. Both are query parameters for
the same reason as `system` above. It is answered from the architecture model the
[architecture import](architecture-import.md) stored, read from the read replica, **never from the
architecture repository**. The time is not written into the pages, because it moves without the documentation
moving - see [Generating the documentation](generation.md#when-a-component-was-last-seen).

```json
{
  "system": "orders",
  "environment": "prod",
  "components": [
    {"name": "orders-intake", "lastSeenAt": "2026-10-22T06:45:21Z", "lastSeen": "2026-10-22 08:45:21", "stale": false},
    {"name": "orders-legacy", "lastSeenAt": "2026-09-30T12:00:00Z", "lastSeen": "2026-09-30 14:00:00", "stale": true},
    {"name": "orders-payment", "lastSeenAt": null, "lastSeen": null, "stale": false}
  ]
}
```

- `components` holds every component of the system in that environment, sorted by name.
- `lastSeenAt` is the instant in UTC, and `lastSeen` the same time as a generated page writes it, in the time
  zone of this service. Both are `null` where no importer reported the component, and a page then shows nothing.
- `stale` is whether nothing has seen the component for 14 days, judged when the request is answered. A page
  that is not generated again therefore still warns once the time is reached.
- A weak `ETag` over the body, `Cache-Control: no-cache`, and `304` for a matching `If-None-Match`, as for the
  excerpts. There is one resource per system, so all component pages of a system share one entity tag.
- `204` without a body where the environment has no such system, no configured site documents the
  environment, or a parameter is missing - for the same reason as the excerpts' `204`.

## Removing custom documentation

Four calls remove what was uploaded, and they are different things. `DELETE /api/docs/custom/sets` removes
**one set** - one subject, in one format, under one structure template. `DELETE /api/docs/custom/subjects`
removes **every set of one subject** and the subject with them - which is also how the documentation of one
component or one library is removed, by naming it with `type` and `component` or `library`. And `DELETE
/api/docs/custom/systems` removes **everything documented for one system**: its own documentation and that of
all its components and libraries, in one call. A subject that has been documented stays in the catalogue with
no set until it is removed itself, which keeps the record of what was once published. And `DELETE
/api/docs/custom/sites?site=<id>` removes **the tree of a static site**, which documents no system; the site is
then published with a generated root page until a tree is uploaded again.

**Not below `/api/uploads`**, because a set outlives every upload that wrote it, and `custom` because what is
removable is the documentation a team wrote: the generated documentation is not addressable at all, since
nothing uploaded it.

The parameters are the ones an upload carries, so a workflow passes what it already knows:

| Parameter              | Sets                       | Subjects             | Systems      |
| ---------------------- | -------------------------- | -------------------- | ------------ |
| `site`                 | optional, the default site | optional             | optional     |
| `type`                 | required                   | required             | not accepted |
| `system`               | required                   | required             | required     |
| `component`, `library` | as the type requires       | as the type requires | not accepted |
| `template`             | required                   | not accepted         | not accepted |
| `source-format`        | required                   | not accepted         | not accepted |
| `location`, `topic`    | for an HTML microsite      | not accepted         | not accepted |

**A parameter the endpoint does not take is refused**, with `400` and `UNKNOWN_PARAMETER`, exactly as on an
upload - and for a sharper reason: a misspelt `site` would otherwise fall through to the default site and
remove *that* site's documentation. Removing a subject removes every set of it whatever their format and
template, and removing a system takes not even a type, so passing one does not narrow the call and is refused
rather than ignored.

A static site's tree is named by its `site` alone, which is required there, and any other parameter is
refused. A site that is not a static site is answered `400`, and one with no tree `404`. **Only there:** a set or
subject removal naming `type=site-docs` is answered `400`, because those two are authorized by a system's role,
which never reaches a static site.

**The roles.** A set and a subject are removed by the pipeline of that system - the same write role an upload
needs - **or** by an administrator of the sites. The administrator is there for documentation no pipeline can
reach any more: a repository that has been archived, a component that was renamed, a team that has been
disbanded. Removing every set of a system is the administrator's alone, because it takes away the
documentation of every component and library of that system, which several teams may own. A static site's tree
is removed by the role that uploads it, `<system-name>_%<site>_@site-uploads_#write`, or by an administrator of
the sites.

Both answer `200` with what was removed and whether a build was asked for, and a set that does not exist
answers `404`. A request that does not describe a subject - a misspelt `type` or `source-format`, a missing
`component` where the type needs one, a `location` passed with Markdown, a site this instance does not serve -
answers `400` with the same problem document an upload is refused with, carrying the same `code`.

**Both ask for the part to be built**: nothing takes a page off a part that is already published, so the pages
disappear with the next build rather than with the call. `buildAsked` says whether that request was accepted;
`false` means the pages stay published until something else asks, not that the removal failed.

```bash
# one set of one component
curl -X DELETE -H "Authorization: Bearer $TOKEN" \
  "$DOC_SERVICE/api/docs/custom/sets?type=component-docs&system=orders&component=orders-intake\
&template=arc42&source-format=markdown"

# everything documented for one component, whatever its format and structure template
curl -X DELETE -H "Authorization: Bearer $TOKEN" \
  "$DOC_SERVICE/api/docs/custom/subjects?type=component-docs&system=orders&component=orders-intake"

# everything documented for one system, its components and its libraries
curl -X DELETE -H "Authorization: Bearer $TOKEN" \
  "$DOC_SERVICE/api/docs/custom/systems?system=orders"

# the tree of a static site
curl -X DELETE -H "Authorization: Bearer $TOKEN" \
  "$DOC_SERVICE/api/docs/custom/sites?site=handbook"
```

## Related

- [Uploads](uploads.md)
- [Architecture](architecture.md)
- [Importing the Governance Service](governance-import.md)
- [Importing the Deployment Log Service](deployment-log-import.md)
- [Security](security.md)


The static site also serves `reaction-graph.json` under each environment's root, subject to the site's access
policy. This is generated data rather than an administration endpoint. See
[Complete reaction graph data](reaction-graphs.md#complete-reaction-graph-data) for the format and unavailable state.
