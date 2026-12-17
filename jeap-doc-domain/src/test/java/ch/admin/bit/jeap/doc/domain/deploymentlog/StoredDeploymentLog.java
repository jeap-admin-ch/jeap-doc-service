package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceRepository;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * What the deployment-log import stored, in memory: the resources and the deployments, already parsed.
 * <p>
 * Stands in for the store and the parser at once. A stored body is a token naming the parsed value, so a test
 * says what the import read rather than how the docs API spells it - the parsing is the adapter's test.
 */
final class StoredDeploymentLog implements DeploymentLogResourceRepository, DeploymentLogResourceContent {

    final InMemoryDeployments deployments = new InMemoryDeployments();

    private final Map<String, Object> parsed = new HashMap<>();
    private final Map<String, DeploymentLogResource> resources = new HashMap<>();

    StoredDeploymentLog environments(DeploymentLogEnvironments environments) {
        return resource(DeploymentLogResourceKind.ENVIRONMENTS, null, environments);
    }

    StoredDeploymentLog systems(DeploymentLogSystems systems) {
        return resource(DeploymentLogResourceKind.SYSTEMS_INDEX, null, systems);
    }

    StoredDeploymentLog currentState(DeploymentLogCurrentState state) {
        return resource(DeploymentLogResourceKind.CURRENT_STATE, state.system(), state);
    }

    StoredDeploymentLog versionFlows(DeploymentLogVersionFlows flows) {
        return resource(DeploymentLogResourceKind.VERSION_FLOWS, flows.system(), flows);
    }

    StoredDeploymentLog jiraProjects(String... keys) {
        return resource(DeploymentLogResourceKind.JIRA_PROJECTS_INDEX, null, List.of(keys));
    }

    /**
     * Lists the Jira projects and gives each one issue deployed at the given time, so that the site documents them
     * while that is within the activity period ({@link DeploymentLogActiveProjects}).
     */
    StoredDeploymentLog activeJiraProjects(Instant deployedAt, String... keys) {
        jiraProjects(keys);
        for (String key : keys) {
            jiraIssues(new DeploymentLogJiraIssues(key, List.of(new DeploymentLogJiraIssues.Issue(key + "-1", null,
                    null, null, new DeploymentLogJiraIssues.LatestDeployment(key + "-deployment", deployedAt),
                    List.of()))));
        }
        return this;
    }

    StoredDeploymentLog jiraIssues(DeploymentLogJiraIssues issues) {
        return resource(DeploymentLogResourceKind.JIRA_ISSUES, issues.project(), issues);
    }

    /** Stores the deployments, each under the day it started on. */
    StoredDeploymentLog deployments(DeploymentLogEntry... entries) {
        for (DeploymentLogEntry entry : entries) {
            String token = "entry:" + entry.externalId();
            parsed.put(token, entry);
            deployments.with(new DeploymentLogDeployment(entry.externalId(),
                    LocalDate.ofInstant(entry.startedAt(), ZoneOffset.UTC), "sha256:" + entry.externalId(),
                    entry.system(), entry.component(), entry.environment(), entry.startedAt(), bytes(token)));
        }
        return this;
    }

    private StoredDeploymentLog resource(DeploymentLogResourceKind kind, String key, Object value) {
        String token = kind + ":" + key;
        parsed.put(token, value);
        // The tag follows the value, as the docs API's follows the content: replaced content has a new tag.
        resources.put(identity(kind, key), new DeploymentLogResource(kind, key,
                "\"" + token + "#" + Objects.hashCode(value) + "\"", bytes(token),
                token.length(), Instant.EPOCH));
        return this;
    }

    @Override
    public Optional<DeploymentLogResource> find(DeploymentLogResourceKind kind, String key) {
        return Optional.ofNullable(resources.get(identity(kind, key)));
    }

    /** The stored resources of one kind, without their content: what tells which projects' issues changed. */
    @Override
    public List<DeploymentLogResourceRef> findRefs(DeploymentLogResourceKind kind) {
        return resources.values().stream()
                .filter(resource -> resource.kind() == kind)
                .map(resource -> new DeploymentLogResourceRef(kind, resource.key(), resource.etag()))
                .toList();
    }

    @Override
    public Optional<DeploymentLogResourceRef> findRef(DeploymentLogResourceKind kind, String key) {
        throw new UnsupportedOperationException("the pages read resources, they do not list them");
    }

    @Override
    public void store(Collection<DeploymentLogResource> stored) {
        throw new UnsupportedOperationException("the pages do not write");
    }

    @Override
    public void replace(DeploymentLogResource index, Collection<DeploymentLogResourceRef> removed) {
        throw new UnsupportedOperationException("the pages do not write");
    }

    @Override
    public void confirm(Collection<DeploymentLogResourceRef> confirmed, Instant checkedAt) {
        throw new UnsupportedOperationException("the pages do not write");
    }

    @Override
    public Optional<DeploymentLogEnvironments> environments(byte[] content) {
        return parsed(content, DeploymentLogEnvironments.class);
    }

    @Override
    public Optional<DeploymentLogSystems> systems(byte[] content) {
        return parsed(content, DeploymentLogSystems.class);
    }

    @Override
    public Optional<DeploymentLogCurrentState> currentState(byte[] content) {
        return parsed(content, DeploymentLogCurrentState.class);
    }

    @Override
    public Optional<DeploymentLogVersionFlows> versionFlows(byte[] content) {
        return parsed(content, DeploymentLogVersionFlows.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Optional<List<String>> jiraProjects(byte[] content) {
        return parsed(content, List.class).map(keys -> (List<String>) keys);
    }

    @Override
    public Optional<DeploymentLogJiraIssues> jiraIssues(byte[] content) {
        return parsed(content, DeploymentLogJiraIssues.class);
    }

    @Override
    public Optional<DeploymentLogEntry> entry(byte[] content) {
        return parsed(content, DeploymentLogEntry.class);
    }

    /** No page is written from the details; the details page reads them live. */
    @Override
    public Optional<DeploymentLogDetails.Deployment> details(byte[] content) {
        return parsed(content, DeploymentLogDetails.Deployment.class);
    }

    private <T> Optional<T> parsed(byte[] content, Class<T> type) {
        Object value = parsed.get(new String(content, StandardCharsets.UTF_8));
        return type.isInstance(value) ? Optional.of(type.cast(value)) : Optional.empty();
    }

    private static String identity(DeploymentLogResourceKind kind, String key) {
        return kind + ":" + (key == null ? "" : DeploymentLogSlugs.keyOf(key));
    }

    private static byte[] bytes(String token) {
        return token.getBytes(StandardCharsets.UTF_8);
    }
}
