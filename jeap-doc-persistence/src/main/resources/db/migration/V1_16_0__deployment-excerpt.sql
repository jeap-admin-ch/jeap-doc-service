-- The latest deployments of each component of an architecture page, on every stage: the deployment excerpt. The
-- system and component are matched ignoring case, as the excerpt matches them, so they are indexed lowered.
create index deploymentlog_deployment_component
    on deploymentlog_deployment (lower(system_name), lower(component), started_at);
