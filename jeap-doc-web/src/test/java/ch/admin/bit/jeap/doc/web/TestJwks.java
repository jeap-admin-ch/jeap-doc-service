package ch.admin.bit.jeap.doc.web;

import ch.admin.bit.jeap.security.test.jws.JwsBuilderFactory;
import ch.admin.bit.jeap.security.test.jws.TestKeyProvider;
import ch.admin.bit.jeap.security.test.jws.TestKeyProviderConfigurationProperties;
import com.nimbusds.jose.jwk.JWKSet;
import com.sun.net.httpserver.HttpServer;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/**
 * The key set of the jEAP test signing key, served outside the service under test.
 * <p>
 * The jEAP test support serves the same key set from inside the running service, but the address of that
 * endpoint has to be configured before the service starts, and on a random port it is only known afterwards.
 * Served from here, the shared context can check real tokens without a fixed port or a context of its own.
 */
public final class TestJwks {

    private static final TestKeyProvider KEYS =
            new TestKeyProvider(new TestKeyProviderConfigurationProperties(), new DefaultResourceLoader());

    private TestJwks() {
    }

    /** Signs tokens with the key whose public half {@link #serve()} publishes. */
    public static JwsBuilderFactory tokens() {
        return new JwsBuilderFactory(KEYS);
    }

    /** Starts serving the key set for the rest of the test JVM and answers its address. */
    static String serve() {
        byte[] keySet = new JWKSet(KEYS.getAuthServerKey().toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/jwks.json", exchange -> {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, keySet.length);
                try (OutputStream body = exchange.getResponseBody()) {
                    body.write(keySet);
                }
            });
            server.start();
            return "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort() + "/jwks.json";
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
