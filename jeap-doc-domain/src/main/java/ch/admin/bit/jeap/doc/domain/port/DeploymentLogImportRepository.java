package ch.admin.bit.jeap.doc.domain.port;

import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportRun;
import ch.admin.bit.jeap.doc.domain.deploymentlog.DeploymentLogImportState;

/**
 * What the last deployment-log import of each run did.
 */
public interface DeploymentLogImportRepository {

    DeploymentLogImportState state(DeploymentLogImportRun run);

    void save(DeploymentLogImportState state);
}
