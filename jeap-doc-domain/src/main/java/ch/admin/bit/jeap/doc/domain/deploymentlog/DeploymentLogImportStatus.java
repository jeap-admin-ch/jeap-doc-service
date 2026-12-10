package ch.admin.bit.jeap.doc.domain.deploymentlog;

import ch.admin.bit.jeap.doc.domain.port.DeploymentLogImportRepository;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

/**
 * What the deployment-log imports have been doing, for the status endpoint.
 */
@Service
@RequiredArgsConstructor
public class DeploymentLogImportStatus {

    private final DeploymentLogUpstream upstream;
    private final DeploymentLogImportRepository imports;

    public boolean isConfigured() {
        return upstream.isConfigured();
    }

    /** One state per run, in the order of {@link DeploymentLogImportRun}. */
    public List<DeploymentLogImportState> states() {
        return Arrays.stream(DeploymentLogImportRun.values()).map(imports::state).toList();
    }
}
