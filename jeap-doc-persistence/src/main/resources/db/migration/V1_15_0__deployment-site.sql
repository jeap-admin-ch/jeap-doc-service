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
