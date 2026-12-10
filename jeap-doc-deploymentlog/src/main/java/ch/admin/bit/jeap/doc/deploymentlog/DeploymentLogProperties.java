package ch.admin.bit.jeap.doc.deploymentlog;

import ch.admin.bit.jeap.doc.upstream.UpstreamClientSettings;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * Where the Deployment Log Service is, and how it is read.
 * <p>
 * Instance-wide, like the Governance Service: one Deployment Log Service records the deployments of every
 * environment. The import's schedule and window are {@code jeap.doc.deploymentlog.import.*} - properties of the
 * domain, in {@code DeploymentLogImportProperties}.
 */
@Data
@ConfigurationProperties("jeap.doc.deploymentlog")
public class DeploymentLogProperties {

    /**
     * Where the Deployment Log Service is, with its context path and without a path below it - the
     * <b>internal</b> host on a platform that gives a service two of them. Null when no Deployment Log Service is
     * configured for this instance.
     */
    private String url;

    /** A blank URL - what {@code ${DEPLOYMENT_LOG_URL:}} gives - is no URL, so it reads as not configured. */
    public void setUrl(String url) {
        this.url = url == null || url.isBlank() ? null : url;
    }

    /**
     * The Spring Security OAuth2 client registration the token is obtained with. The client needs the role
     * {@code deployment-documentation} / {@code read} on the Deployment Log Service's authorization server.
     */
    private String clientRegistration;

    /**
     * What the client does when the Deployment Log Service is slow.
     */
    private UpstreamClientSettings client = new UpstreamClientSettings();

    /**
     * The largest body this service reads. The version flows of a system list every version of every
     * component, and a day lists every deployment of it in full, so this is generous.
     */
    private DataSize maxResourceSize = DataSize.ofMegabytes(16);
}
