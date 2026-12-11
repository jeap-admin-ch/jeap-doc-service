package ch.admin.bit.jeap.doc.domain.port;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogCurrentState;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogDetails;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEntry;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogEnvironments;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogJiraIssues;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogSystems;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogVersionFlows;

import java.util.List;
import java.util.Optional;

/**
 * Turns what the deployment-log import stored into what a page is written from.
 * <p>
 * Nothing here calls the Deployment Log Service. It only knows the shape of the JSON the import stored as it
 * arrived. Every method answers empty where the stored bytes cannot be read: a defect to log and leave out of the
 * site rather than fail the whole build over.
 */
public interface DeploymentLogResourceContent {

    Optional<DeploymentLogEnvironments> environments(byte[] content);

    Optional<DeploymentLogSystems> systems(byte[] content);

    Optional<DeploymentLogCurrentState> currentState(byte[] content);

    Optional<DeploymentLogVersionFlows> versionFlows(byte[] content);

    /** The keys of the projects the Jira projects index lists. */
    Optional<List<String>> jiraProjects(byte[] content);

    Optional<DeploymentLogJiraIssues> jiraIssues(byte[] content);

    /** What a list shows of one stored deployment. */
    Optional<DeploymentLogEntry> entry(byte[] content);

    /** What the details page of one stored deployment shows of it, and nothing else of the payload. */
    Optional<DeploymentLogDetails.Deployment> details(byte[] content);
}
