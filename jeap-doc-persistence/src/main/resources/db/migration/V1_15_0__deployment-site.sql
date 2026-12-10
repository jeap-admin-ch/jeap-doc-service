-- What the deployment site reads besides what the import already indexed.

-- The recent deployments of every system on one stage, the newest first: the overview per stage.
create index deploymentlog_deployment_environment
    on deploymentlog_deployment (environment, started_at);

-- When the first webhook call a pending build serves was received, for the webhook-to-publication metric. Null for
-- a request no webhook call asked for; a request that is joined keeps the earlier instant.
alter table documentation_build_request
    add column notified_at timestamp with time zone;
