-- What the deployment site reads besides what the import already indexed.

-- The recent deployments of every system on one stage, the newest first: the overview per stage. The environment is
-- matched ignoring case, as the page plan matches it, so it is indexed lowered.
create index deploymentlog_deployment_environment
    on deploymentlog_deployment (lower(environment), started_at);

-- The history of one system on one stage matches the environment ignoring case too.
drop index deploymentlog_deployment_system;
create index deploymentlog_deployment_system
    on deploymentlog_deployment (lower(system_name), lower(environment), started_at);

-- When the first webhook call a pending build serves was received, for the webhook-to-publication metric. Null for
-- a request no webhook call asked for; a request that is joined keeps the earlier instant.
alter table documentation_build_request
    add column notified_at timestamp with time zone;

-- The pages each published deployment site has, as the details read API links to them: one lookup per site, that of
-- its newest publication, replaced whole by the build that published it. The keys are the names folded to lower case.
create table deploymentlog_link_lookup
(
    site_id      varchar                  not null primary key,
    generated_at timestamp with time zone not null
);

-- SYSTEM: a system's overview by name_key; COMPONENT: a component's page by name_key (its system) and component_key;
-- ISSUE: an issue's view by name_key (its key). component_key is empty but for a component.
create table deploymentlog_link_page
(
    site_id       varchar not null references deploymentlog_link_lookup (site_id) on delete cascade,
    kind          varchar not null,
    name_key      varchar not null,
    component_key varchar not null,
    path          varchar not null
);

create index deploymentlog_link_page_site on deploymentlog_link_page (site_id);
