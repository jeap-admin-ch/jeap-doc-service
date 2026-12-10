package ch.admin.bit.jeap.doc.deploymentlog;

import ch.admin.bit.jeap.doc.upstream.UpstreamHttp;
import ch.admin.bit.jeap.doc.upstream.UpstreamRetries;
import ch.admin.bit.jeap.security.restclient.JeapOAuth2RestClientBuilderFactory;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The one client of the Deployment Log Service, built once while the service starts.
 * <p>
 * The token is a client-credentials token of this service, carrying {@code deployment-documentation} /
 * {@code read}.
 */
class DeploymentLogClients {

    private final RestClient client;
    private final String url;
    private final RetryTemplate retries;
    private final JsonMapper json;

    /**
     * @param clientBuilders null when no Deployment Log Service is configured for this instance
     */
    DeploymentLogClients(DeploymentLogProperties properties, JeapOAuth2RestClientBuilderFactory clientBuilders,
                         JsonMapper json) {
        this.url = properties.getUrl();
        this.json = json;
        this.retries = UpstreamRetries.of(properties.getClient());
        this.client = properties.getUrl() == null ? null
                : UpstreamHttp.client(properties.getUrl(), properties.getClientRegistration(),
                        properties.getClient(), clientBuilders, json);
    }

    boolean isConfigured() {
        return client != null;
    }

    Optional<String> url() {
        return Optional.ofNullable(url);
    }

    /** Every request made through here is a {@code GET} with no body, which is what makes retrying it safe. */
    <T> T retrying(Supplier<T> request) {
        // invoke rethrows the last original exception, so a caller still sees the UpstreamException.
        return retries.invoke(request);
    }

    /**
     * A conditional, bounded {@code GET} of one path below the configured URL. The path is appended to the URL
     * rather than resolved against it, so that the Deployment Log Service's context path is kept.
     */
    UpstreamHttp.Answer getBounded(String path, String knownEtag, long cap) {
        return UpstreamHttp.getBounded(json, client, URI.create(withoutTrailingSlash(url) + path), knownEtag, cap);
    }

    private static String withoutTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    JsonMapper json() {
        return json;
    }
}
