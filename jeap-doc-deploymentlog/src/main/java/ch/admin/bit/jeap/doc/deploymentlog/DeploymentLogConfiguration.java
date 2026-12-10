package ch.admin.bit.jeap.doc.deploymentlog;

import ch.admin.bit.jeap.doc.domain.port.DeploymentLogResourceContent;
import ch.admin.bit.jeap.doc.domain.port.DeploymentLogUpstream;
import ch.admin.bit.jeap.doc.upstream.UpstreamChecks;
import ch.admin.bit.jeap.security.restclient.JeapOAuth2RestClientBuilderFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;

/**
 * Wires the client of the Deployment Log Service, and refuses to start when it is configured wrongly.
 * <p>
 * The upstream is not called while the service starts: an instance must not fail to boot because a neighbor
 * is deploying.
 */
@Slf4j
@AutoConfiguration
@EnableConfigurationProperties(DeploymentLogProperties.class)
public class DeploymentLogConfiguration {

    /** The OAuth2 client is asked for rather than injected: an instance without a Deployment Log Service has none. */
    @Bean
    DeploymentLogClients deploymentLogClients(DeploymentLogProperties properties, JsonMapper json,
                                              ObjectProvider<JeapOAuth2RestClientBuilderFactory> clientBuilders,
                                              ObjectProvider<ClientRegistrationRepository> clientRegistrations) {
        check(properties, clientRegistrations.getIfUnique());
        report(properties);
        return properties.getUrl() == null
                ? new DeploymentLogClients(properties, null, json)
                : new DeploymentLogClients(properties, clientBuilders.getObject(), json);
    }

    @Bean
    DeploymentLogUpstream deploymentLogUpstream(DeploymentLogClients clients, DeploymentLogProperties properties,
                                                Clock clock) {
        return new DeploymentLogUpstreamAdapter(clients, properties, clock);
    }

    /** Reads what the import stored. It calls no upstream, so it is there on an instance without one too. */
    @Bean
    DeploymentLogResourceContent deploymentLogResourceContent(JsonMapper json) {
        return new DeploymentLogResourceContentAdapter(json);
    }

    private static void check(DeploymentLogProperties properties,
                              ClientRegistrationRepository clientRegistrations) {
        if (properties.getMaxResourceSize() == null || properties.getMaxResourceSize().toBytes() <= 0) {
            throw new IllegalStateException("jeap.doc.deploymentlog.max-resource-size must be positive.");
        }
        if (properties.getUrl() == null) {
            // Not configured is a legitimate instance: one that publishes no deployment documentation.
            return;
        }
        UpstreamChecks.requireAnAbsoluteUrl("jeap.doc.deploymentlog.url", properties.getUrl());
        UpstreamChecks.requireAClientRegistration("jeap.doc.deploymentlog.client-registration",
                properties.getClientRegistration(), "<system-name>_@deployment-documentation_#read",
                clientRegistrations);
    }

    private static void report(DeploymentLogProperties properties) {
        if (properties.getUrl() == null) {
            log.info("No Deployment Log Service is configured, so no deployment log is imported. Configure "
                     + "jeap.doc.deploymentlog.url.");
            return;
        }
        log.info("The Deployment Log Service is read from {} as the client {}.", properties.getUrl(),
                properties.getClientRegistration());
    }
}
