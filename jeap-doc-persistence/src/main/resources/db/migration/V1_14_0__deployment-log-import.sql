-- What the deployment-log import stores: the state of each run, the resources of the Deployment Log Service's
-- /docs-api that are kept as they arrive, and the deployments with the days they were read by.

-- What the last run of one kind (SCOPED, HOURLY or FULL) did.
create table deploymentlog_import
(
    run                varchar not null primary key,
    deployment_count   bigint  not null default 0,
    -- How many deployments were stored when the run last succeeded. Null until it has.
    last_success_count bigint,
    -- What the last run did, as the name of a DeploymentLogImportOutcome. Null until the run has happened.
    last_outcome       varchar,
    last_attempt_at    timestamp with time zone,
    last_success_at    timestamp with time zone,
    -- When the run last ended with nothing failed, skipped items allowed. Null until it has.
    last_complete_at   timestamp with time zone,
    failure_reason     varchar
);

-- One resource stored as it arrived: the environments, the systems and Jira projects indexes, and the current
-- state, version flows and Jira issues they list. Nothing here parses the content.
create table deploymentlog_resource
(
    id            bigint                   not null primary key,
    kind          varchar                  not null,
    -- The system name or project key, null for the ENVIRONMENTS and index rows, of which there is one each.
    resource_key  varchar,
    -- The ETag header verbatim, quotes and all: it goes back as If-None-Match.
    etag          varchar                  not null,
    content       bytea                    not null,
    size_in_bytes bigint                   not null,
    imported_at   timestamp with time zone not null,
    -- When the entity tag was last confirmed unchanged, without rewriting the content.
    checked_at    timestamp with time zone not null
);
-- One resource per kind and key. The null key is folded to '' so that each unkeyed kind has at most one row,
-- and the key is folded the way the code compares it.
create unique index deploymentlog_resource_identity
    on deploymentlog_resource (kind, lower(coalesce(resource_key, '')));

create sequence deploymentlog_resource_id_seq increment by 1;

-- One day deployments started on, as the Deployment Log Service counts days.
create table deploymentlog_day
(
    day              date                     not null primary key,
    -- The ETag header of the day verbatim. Null when the day is stale - a webhook call reported a change on
    -- it - so that the next hourly run reads it whatever the index says.
    etag             varchar,
    deployment_count integer                  not null,
    imported_at      timestamp with time zone not null,
    checked_at       timestamp with time zone not null
);

-- One deployment or undeployment: the key columns read off the payload, and the payload as it arrived.
create table deploymentlog_deployment
(
    external_id varchar                  not null primary key,
    day         date                     not null references deploymentlog_day (day) on delete cascade,
    -- The tag the payload lists, without the quotes of the header.
    etag        varchar                  not null,
    system_name varchar                  not null,
    component   varchar                  not null,
    environment varchar                  not null,
    started_at  timestamp with time zone not null,
    content     bytea                    not null,
    imported_at timestamp with time zone not null
);
create index deploymentlog_deployment_day on deploymentlog_deployment (day);
create index deploymentlog_deployment_system
    on deploymentlog_deployment (lower(system_name), environment, started_at);
