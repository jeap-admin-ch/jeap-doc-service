package ch.admin.bit.jeap.doc.reactionobserver;

import ch.admin.bit.jeap.doc.domain.architecture.ObservedReactions.*;
import ch.admin.bit.jeap.doc.domain.architecture.imports.ReactionGraph;
import ch.admin.bit.jeap.doc.domain.port.ArchitectureModelUnavailableException;
import ch.admin.bit.jeap.doc.domain.port.GraphFetch;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.unit.DataSize;

import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Complete snapshot requests against a real HTTP server. */
class ReactionObserverUpstreamTest {

    private static final String ENVIRONMENT = "dev";

    private WireMockServer observer;
    private ReactionObserverUpstream upstream;
    private final ReactionObserverProperties properties = new ReactionObserverProperties();

    @BeforeEach
    void setUp() {
        // Gzip off: wiremock appends "--gzip" to an entity tag it compresses, and these tests are about the
        // tag arriving verbatim. No retries: a test that asserts a failure should not wait one out.
        observer = new WireMockServer(options().dynamicPort().gzipDisabled(true));
        observer.start();
        properties.getEnvironments().put(ENVIRONMENT, new ReactionObserverProperties.Environment());
        upstream = new ReactionObserverUpstream(
                TestClients.of(ENVIRONMENT, observer.baseUrl(), client -> client.setRetries(0)),
                properties);
    }

    @AfterEach
    void tearDown() {
        observer.stop();
    }

    @Test
    void fullGraphNeverReusesATagFromAnotherApiVersion() {
        stub("/api/v2/graphs", 200, fullGraphPayload("0"), "\"new-tag\"");
        GraphFetch.Stored stored = (GraphFetch.Stored) upstream.fullGraph(ENVIRONMENT, "\"old-tag\"", "observer-v1");
        observer.verify(getRequestedFor(urlEqualTo("/api/v2/graphs")).withoutHeader("If-None-Match"));
        assertThat(stored.graph().sourceFormat()).isEqualTo("observer-v2");
        var content = new ReactionObserverGraphContent(tools.jackson.databind.json.JsonMapper.builder().build());
        assertThat(content.readFull(stored.graph().data()).identityScheme()).isEqualTo("observer-v2");
        stub("/api/v2/graphs", 304, "", null);
        assertThat(upstream.fullGraph(ENVIRONMENT, "\"old-tag\"", "observer-v1")).isInstanceOf(GraphFetch.Skipped.class);
    }

    @Test
    void v1PayloadAtV2EndpointIsRejectedButStoredV1RemainsReadable() {
        String payload = """
                {"graph":{"nodes":[
                  {"nodeType":"MESSAGE","id":9007199254740993,"messageType":"OrderCreatedEvent"},
                  {"nodeType":"REACTION","id":1,"component":"intake","median":0}],
                 "edges":[{"edgeType":"TRIGGER","sourceId":9007199254740993,"targetReactionId":1}]}}
                """;
        stub("/api/v2/graphs", 200, payload, "tag");
        assertThat(upstream.fullGraph(ENVIRONMENT, "old", "observer-v1"))
                .isInstanceOf(GraphFetch.Skipped.class);
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        byte[] stored = json.writeValueAsBytes(java.util.Map.of("sourceFormat", "observer-v1",
                "graph", json.readTree(payload).path("graph")));
        var previous = new ReactionObserverGraphContent(json).readFull(stored);
        assertThat(previous.identityScheme()).isEqualTo("observer-v1");
        assertThat(previous.messages().getFirst().identity()).isEqualTo(new Identity("MESSAGE", "9007199254740993"));
        assertThat(previous.triggers()).containsExactly(new ObservedTrigger(
                previous.messages().getFirst().identity(), previous.reactions().getFirst().identity()));
    }

    @Test
    void mixedV2ContractRetainsExtensionsAndPropagatesStatusChanges() {
        String payload = """
                {"fingerprint":"mixed","futureField":true,"graph":{"nodes":[
                  {"nodeType":"MESSAGE","id":"I1","interfaceType":"event","fqn":"OrderCreatedEvent/priority","messageType":"OrderCreatedEvent","variant":"priority"},
                  {"nodeType":"HTTP_OPERATION","id":"I2","interfaceType":"http_request","fqn":"catalog GET /items/{id}?name=a&b#% ü","provider":"catalog","method":"GET","path":"/items/{id}?name=a&b#% ü"},
                  {"nodeType":"INTERFACE","id":"I3","interfaceType":"scheduled","fqn":"nightly"},
                  {"nodeType":"FUTURE_INTERFACE","id":"I4","interfaceType":"future","fqn":"future:/?#% & ü","extra":true},
                  {"nodeType":"REACTION","id":"R1","system":"orders","component":"intake","median":0,"status":"ACTIVE","reactionModelVersion":7,"unidentifiedActionsRatio":0.25,"groupKey":"orders/intake"},
                  {"nodeType":"REACTION","id":"R0","system":"orders","component":"intake","median":2,"status":"FUTURE_STATUS"}],
                 "edges":[
                  {"edgeType":"TRIGGER","sourceId":"I1","targetId":"R1"},
                  {"edgeType":"ACTION","sourceId":"R1","targetId":"I2"},
                  {"edgeType":"ACTION","sourceId":"R1","targetId":"I3"},
                  {"edgeType":"ACTION","sourceId":"R0","targetId":"I4"},
                  {"edgeType":"PREDECESSOR","sourceId":"R1","targetId":"R0"},
                  {"edgeType":"FUTURE_EDGE","sourceId":"I3","targetId":"I4"}]}}
                """;
        var content = new ReactionObserverGraphContent(tools.jackson.databind.json.JsonMapper.builder().build());
        stub("/api/v2/graphs", 200, payload, "first");
        var first = ((GraphFetch.Stored) upstream.fullGraph(ENVIRONMENT, null, null)).graph();
        var mapped = content.readFull(first.data());
        assertThat(first.drawableNodes()).isEqualTo(6);
        assertThat(mapped.interfaces()).hasSize(4);
        assertThat(mapped.interfaces().get(1)).isEqualTo(new ObservedHttpOperation(
                new Identity("INTERFACE", "I2"),
                "http_request", "catalog GET /items/{id}?name=a&b#% ü", "catalog", "GET", "/items/{id}?name=a&b#% ü"));
        assertThat(mapped.interfaces().get(3)).isEqualTo(new ObservedGenericInterface(
                new Identity("INTERFACE", "I4"),
                "FUTURE_INTERFACE", "future", "future:/?#% & ü"));
        assertThat(mapped.reactions().getFirst().status()).isEqualTo(ReactionStatus.ACTIVE);
        assertThat(mapped.reactions().getFirst().reactionModelVersion()).isEqualTo(7);
        assertThat(mapped.reactions().getFirst().unidentifiedActionsRatio()).isEqualByComparingTo("0.25");
        assertThat(mapped.reactions().getFirst().groupKey()).isEqualTo("orders/intake");
        assertThat(mapped.reactions().getLast().status()).isEqualTo(ReactionStatus.UNKNOWN);
        assertThat(mapped.actions()).hasSize(3);
        assertThat(mapped.triggers()).hasSize(1);
        assertThat(mapped.predecessors()).singleElement().satisfies(edge -> {
            assertThat(edge.successor()).isEqualTo(mapped.reactions().getFirst().identity());
            assertThat(edge.predecessor()).isEqualTo(mapped.reactions().getLast().identity());
        });
        stub("/api/v2/graphs", 200, payload.replace("ACTIVE", "SUPERSEDED"), "second");
        var second = ((GraphFetch.Stored) upstream.fullGraph(ENVIRONMENT, first.etag(), first.sourceFormat())).graph();
        assertThat(second.etag()).isEqualTo("second");
        assertThat(content.readFull(second.data()).reactions().getFirst().status()).isEqualTo(ReactionStatus.SUPERSEDED);
        observer.verify(getRequestedFor(urlEqualTo("/api/v2/graphs")).withHeader("If-None-Match", equalTo("first")));
        assertThat(observer.getAllServeEvents()).hasSize(2);
    }

    @Test
    void isConfiguredFor_thenOnlyTheEnvironmentThatNamesAnObserver() {
        assertThat(upstream.isConfiguredFor(ENVIRONMENT)).isTrue();
        assertThat(upstream.isConfiguredFor("prod")).isFalse();
    }

    @Test
    void fullGraphPreservesCrossComponentEdgesVariantsAndZeroMedians() {
        stub("/api/v2/graphs", 200, fullGraphPayload("0"), "\"full-tag\"");
        GraphFetch fetched = upstream.fullGraph(ENVIRONMENT, null, null);
        assertThat(fetched).isInstanceOf(GraphFetch.Stored.class);
        ReactionGraph graph = ((GraphFetch.Stored) fetched).graph();
        var mapped = new ReactionObserverGraphContent(tools.jackson.databind.json.JsonMapper.builder().build())
                .readFull(graph.data());
        assertThat(mapped.messages()).singleElement().satisfies(message -> {
            assertThat(message.identity().key()).isEqualTo("I9007199254740993");
            assertThat(message.variant()).isEqualTo("priority");
        });
        assertThat(mapped.reactions()).hasSize(2);
        assertThat(mapped.reactions().getFirst().median()).isEqualByComparingTo("0");
        assertThat(mapped.triggers()).singleElement().satisfies(trigger -> {
            assertThat(trigger.interfaceId()).isEqualTo(mapped.messages().getFirst().identity());
            assertThat(trigger.reactionId()).isEqualTo(mapped.reactions().getLast().identity());
        });
        assertThat(mapped.actions()).singleElement().satisfies(action -> {
            assertThat(action.reactionId()).isEqualTo(mapped.reactions().getFirst().identity());
            assertThat(action.interfaceId()).isEqualTo(mapped.messages().getFirst().identity());
        });
        assertThat(graph.etag()).isEqualTo("\"full-tag\"");
        stub("/api/v2/graphs", 304, "");
        assertThat(upstream.fullGraph(ENVIRONMENT, graph.etag(), graph.sourceFormat())).isInstanceOf(GraphFetch.Unchanged.class);
        observer.verify(getRequestedFor(urlEqualTo("/api/v2/graphs"))
                .withHeader("If-None-Match", equalTo("\"full-tag\"")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/observer", "/observer/", "/observer////"})
    void fullGraphRetainsTheObserversContextPath(String contextPath) {
        upstream = new ReactionObserverUpstream(
                TestClients.of(ENVIRONMENT, observer.baseUrl() + contextPath, client -> client.setRetries(0)), properties);
        stub("/observer/api/v2/graphs", 200, fullGraphPayload("1"), "tag");
        assertThat(upstream.fullGraph(ENVIRONMENT, null, null)).isInstanceOf(GraphFetch.Stored.class);
        observer.verify(getRequestedFor(urlEqualTo("/observer/api/v2/graphs")));
    }

    @Test
    void invalidFullGraphIsNotOfferedForStorage() {
        for (String median : List.of("null", "-1", "\"unknown\"")) {
            stub("/api/v2/graphs", 200, fullGraphPayload(median), "tag");
            assertThat(upstream.fullGraph(ENVIRONMENT, null, null)).isInstanceOf(GraphFetch.Skipped.class);
        }
        stub("/api/v2/graphs", 200, fullGraphPayload("1").replace("targetId\":\"R3\"", "targetId\":\"R4\""), "tag");
        assertThat(upstream.fullGraph(ENVIRONMENT, null, null)).isInstanceOf(GraphFetch.Skipped.class);
        stub("/api/v2/graphs", 200, "{\"graph\":{}}", "tag");
        assertThat(upstream.fullGraph(ENVIRONMENT, null, null)).isInstanceOf(GraphFetch.Skipped.class);
    }

    @Test
    void distinctTriggersOfOneReactionAreNotOfferedForStorage() {
        stub("/api/v2/graphs", 200, """
                {"graph":{"nodes":[
                  {"nodeType":"MESSAGE","id":"I1","interfaceType":"event","fqn":"A","messageType":"A"},
                  {"nodeType":"MESSAGE","id":"I2","interfaceType":"event","fqn":"B","messageType":"B"},
                  {"nodeType":"REACTION","id":"R3","component":"service","median":1}],
                 "edges":[
                  {"edgeType":"TRIGGER","sourceId":"I1","targetId":"R3"},
                  {"edgeType":"TRIGGER","sourceId":"I2","targetId":"R3"}]}}
                """, "new-tag");
        assertThat(upstream.fullGraph(ENVIRONMENT, "old-tag", "observer-v1"))
                .isEqualTo(GraphFetch.skipped("A reaction cannot have multiple triggers"));
    }

    @Test
    void unsuccessfulResponsesAreNeverOfferedForStorage() {
        stub("/api/v2/graphs", 200, fullGraphPayload("1"), null);
        assertThat(upstream.fullGraph(ENVIRONMENT, null, null)).isInstanceOf(GraphFetch.Skipped.class);
        stub("/api/v2/graphs", 200, "not json", "tag");
        assertThat(upstream.fullGraph(ENVIRONMENT, null, null)).isInstanceOf(GraphFetch.Skipped.class);
        stub("/api/v2/graphs", 200, "{}", "tag");
        assertThat(upstream.fullGraph(ENVIRONMENT, null, null)).isInstanceOf(GraphFetch.Skipped.class);
        observer.stubFor(get(urlEqualTo("/api/v2/graphs")).willReturn(aResponse().withStatus(302)
                .withHeader("Location", "/elsewhere")));
        assertThat(upstream.fullGraph(ENVIRONMENT, null, null)).isInstanceOf(GraphFetch.Skipped.class);
        observer.verify(0, getRequestedFor(urlEqualTo("/elsewhere")));
        properties.setMaxGraphSize(DataSize.ofBytes(10));
        stub("/api/v2/graphs", 200, fullGraphPayload("1"), "tag");
        assertThat(upstream.fullGraph(ENVIRONMENT, null, null)).isInstanceOf(GraphFetch.Skipped.class);
    }

    @Test
    void failedRequestsNameTheEnvironmentAndStatus() {
        for (int status : List.of(401, 403, 404, 500)) {
            stub("/api/v2/graphs", status, "", null);
            assertThatThrownBy(() -> upstream.fullGraph(ENVIRONMENT, null, null))
                    .isInstanceOf(ArchitectureModelUnavailableException.class)
                    .hasMessageContaining(ENVIRONMENT).hasMessageContaining(Integer.toString(status));
        }
    }

    private static String fullGraphPayload(String median) {
        return """
                {"fingerprint":"full","graph":{"nodes":[
                  {"nodeType":"MESSAGE","id":"I9007199254740993","interfaceType":"event","fqn":"OrderCreatedEvent/priority","messageType":"OrderCreatedEvent","variant":"priority"},
                  {"nodeType":"REACTION","id":"R2","component":"orders","median":%s},
                  {"nodeType":"REACTION","id":"R3","component":"shipping","median":12}],
                 "edges":[{"edgeType":"ACTION","sourceId":"R2","targetId":"I9007199254740993"},
                          {"edgeType":"TRIGGER","sourceId":"I9007199254740993","targetId":"R3"}]}}
                """.formatted(median);
    }

    private void stub(String path, int status, String body) {
        stub(path, status, body, null);
    }

    private void stub(String path, int status, String body, String etag) {
        var answer = aResponse().withStatus(status)
                .withHeader("Content-Type", "application/json")
                .withBody(body);
        if (etag != null) {
            answer = answer.withHeader("ETag", etag);
        }
        observer.stubFor(get(urlEqualTo(path)).willReturn(answer));
    }
}
