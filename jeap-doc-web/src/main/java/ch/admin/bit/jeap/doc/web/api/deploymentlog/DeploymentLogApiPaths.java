package ch.admin.bit.jeap.doc.web.api.deploymentlog;

/**
 * The paths of the deployment-log import. Its own root, like the governance webhook: a call reports a
 * deployment, which is not a request to publish anything.
 */
final class DeploymentLogApiPaths {

    static final String DEPLOYMENT_LOG = "/api/deployment-log";

    /** Where the Deployment Log Service calls when a deployment starts or finishes. */
    static final String WEBHOOK = DEPLOYMENT_LOG + "/webhook";

    /** What the imports have been doing. A {@code POST} here asks for a full import. */
    static final String IMPORTS = DEPLOYMENT_LOG + "/imports";

    private DeploymentLogApiPaths() {
    }
}
