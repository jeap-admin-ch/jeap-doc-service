package ch.admin.bit.jeap.doc.domain.deploymentlog;

import java.util.List;

/**
 * The resources of the Deployment Log Service's {@code /docs-api} that are stored as they arrive. The deployment
 * days and the deployments are stored apart, with key columns of their own.
 */
public enum DeploymentLogResourceKind {

    /** The environments in staging order, and the start and end stage of the version flows. No key. */
    ENVIRONMENTS,

    /** Every system with its components, and the tags of its two resources. No key. */
    SYSTEMS_INDEX,

    /** One system's deployed versions per component and environment. Keyed by the system name. */
    CURRENT_STATE,

    /** One system's versions per component, with latency, Jira issues and deployments. Keyed by the system name. */
    VERSION_FLOWS,

    /** Every Jira project deployments name issues of, with the tag of its issues. No key. */
    JIRA_PROJECTS_INDEX,

    /** The issues of one Jira project, with how far their code got. Keyed by the project key. */
    JIRA_ISSUES;

    /** The kinds of resource an index lists, empty for a kind that is not an index. */
    public List<DeploymentLogResourceKind> listedKinds() {
        return switch (this) {
            case SYSTEMS_INDEX -> List.of(CURRENT_STATE, VERSION_FLOWS);
            case JIRA_PROJECTS_INDEX -> List.of(JIRA_ISSUES);
            default -> List.of();
        };
    }

    /** Whether a resource of this kind is addressed by a key - a system name or a project key. */
    public boolean isKeyed() {
        return this == CURRENT_STATE || this == VERSION_FLOWS || this == JIRA_ISSUES;
    }
}
