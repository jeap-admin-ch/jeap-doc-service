package ch.admin.bit.jeap.doc.domain.port;

/**
 * The Deployment Log Service's {@code /docs-api} could not be read. What is stored is left as it is, and the
 * previously published site stays served.
 */
public class DeploymentLogUnavailableException extends RuntimeException {

    public DeploymentLogUnavailableException(String message) {
        super(message);
    }

    public DeploymentLogUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
