-- The latest deployments of each component of an architecture page, on every stage: the deployment excerpt. The
-- component is matched ignoring case, as the excerpt matches it, so it is indexed lowered.
create index deploymentlog_deployment_component
    on deploymentlog_deployment (lower(component), started_at);
