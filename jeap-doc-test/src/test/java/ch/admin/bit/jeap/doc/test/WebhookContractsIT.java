package ch.admin.bit.jeap.doc.test;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Objects;

/**
 * Runs {@link PactProviderTestBase} as an instance does, against a pact of this module rather than one from the
 * broker: each webhook is called with the token its caller gets, and a call without a token is refused.
 * <p>
 * The pact is handed over the way the verification workflow of an instance hands over a pact from the broker:
 * as {@code pact.filter.pacturl}, with the consumer it belongs to. The loader reads that URL over HTTP, so the
 * pact is served from here.
 * <p>
 * The application name stands in for an instance's own, which is the audience its tokens are addressed to.
 */
@TestPropertySource(properties = "spring.application.name=orders-doc-service")
class WebhookContractsIT extends PactProviderTestBase {

    private static final String PACT = "/pacts/webhooks.json";
    private static final String CONSUMER = "webhook-test-consumer";

    private static final String PACT_URL = "pact.filter.pacturl";
    private static final String CONSUMERS = "pact.filter.consumers";
    /** The loader refuses to start without a broker, even when the pact is handed over directly. */
    private static final String BROKER_URL = "pactbroker.url";

    private static HttpServer pactServer;

    @BeforeAll
    static void serveThePactOfThisModule() throws IOException {
        byte[] pact;
        try (InputStream in = Objects.requireNonNull(WebhookContractsIT.class.getResourceAsStream(PACT))) {
            pact = in.readAllBytes();
        }
        pactServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        pactServer.createContext(PACT, exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, pact.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(pact);
            }
        });
        pactServer.start();
        String root = "http://localhost:" + pactServer.getAddress().getPort();

        Pacticipants.setDocServicePacticipant("orders-doc-service");
        System.setProperty(BROKER_URL, root);
        System.setProperty(PACT_URL, root + PACT);
        System.setProperty(CONSUMERS, CONSUMER);
    }

    @AfterAll
    static void stopServingThePact() {
        System.clearProperty(PACT_URL);
        System.clearProperty(CONSUMERS);
        System.clearProperty(BROKER_URL);
        System.clearProperty(Pacticipants.DOC_SERVICE_PROPERTY_NAME);
        if (pactServer != null) {
            pactServer.stop(0);
        }
    }
}
