package io.kestra.plugin.huawei.geminidb;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.http.Fault;
import io.kestra.core.http.client.configurations.ProxyConfiguration;
import io.kestra.core.models.property.Property;
import io.kestra.core.utils.IdUtils;
import io.kestra.plugin.huawei.TestProxy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

import java.net.Proxy;
import java.net.ServerSocket;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Runs against DynamoDB Local like the rest of the GeminiDB suite; the proxy sits in front of it. */
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class GeminiDbProxyTest extends AbstractGeminiDbTest {

    @Test
    void getItem_throughAuthenticatedProxy_succeeds() throws Exception {
        var id = IdUtils.create();
        rawClient.putItem(builder -> builder
            .tableName(testTableName)
            .item(Map.of("id", AttributeValue.fromS(id), "firstname", AttributeValue.fromS("Jane"))));

        try (var proxy = new TestProxy()) {
            var task = applyGeminiDbConfig(GetItem.builder())
                .key(Property.ofValue(Map.of("id", id)))
                .proxy(proxy.configuration())
                .build();

            var output = task.run(runContextFactory.of(Collections.emptyMap()));

            assertThat(output.getRow().get("firstname"), equalTo("Jane"));
            assertThat(proxy.accepted(), hasItem(startsWith("POST " + TEST_ENDPOINT)));
            // The first request is answered 407 and replayed with credentials.
            assertThat(proxy.rejections().isEmpty(), equalTo(false));
        }
    }

    @Test
    void getItem_withoutProxy_doesNotUseOne() throws Exception {
        try (var proxy = new TestProxy()) {
            var task = applyGeminiDbConfig(GetItem.builder())
                .key(Property.ofValue(Map.of("id", IdUtils.create())))
                .build();

            task.run(runContextFactory.of(Collections.emptyMap()));

            assertThat(proxy.accepted(), empty());
        }
    }

    @Test
    void getItem_withWrongProxyCredentials_failsWithoutReachingTheInstance() throws Exception {
        try (var proxy = new TestProxy()) {
            var task = applyGeminiDbConfig(GetItem.builder())
                .key(Property.ofValue(Map.of("id", IdUtils.create())))
                .proxy(proxy.configuration(TestProxy.USERNAME, "wrong"))
                .build();

            var ex = assertThrows(Exception.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

            assertThat(proxy.accepted(), empty());
            assertThat(ex.getMessage(), containsString("HTTP proxy localhost:" + proxy.port()));
            assertThat(ex.getMessage(), containsString("407"));
            assertThat(ex.getMessage(), not(containsString("wrong")));
        }
    }

    @Test
    void getItem_withUnreachableProxy_namesTheProxy() throws Exception {
        int deadPort;
        try (var socket = new ServerSocket(0)) {
            deadPort = socket.getLocalPort();
        }
        var proxy = ProxyConfiguration.builder()
            .type(Property.ofValue(Proxy.Type.HTTP))
            .address(Property.ofValue("localhost"))
            .port(Property.ofValue(deadPort))
            .build();
        var task = applyGeminiDbConfig(GetItem.builder())
            .key(Property.ofValue(Map.of("id", IdUtils.create())))
            .proxy(proxy)
            .build();

        var ex = assertThrows(Exception.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

        assertThat(ex.getMessage(), containsString("HTTP proxy localhost:" + deadPort));
    }

    // A client-side failure that is not the proxy's doing (the instance drops the connection after a
    // working, authenticated proxy forwarded the request) must keep its own message.
    @Test
    void getItem_nonProxyClientFailure_isNotAttributedToTheProxy() throws Exception {
        var origin = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());
        origin.start();
        origin.stubFor(WireMock.post(WireMock.anyUrl())
            .willReturn(WireMock.aResponse()
                .withFault(Fault.CONNECTION_RESET_BY_PEER)));
        try (var proxy = new TestProxy()) {
            var task = applyGeminiDbConfig(GetItem.builder())
                .endpoint(Property.ofValue("http://localhost:" + origin.port()))
                .key(Property.ofValue(Map.of("id", IdUtils.create())))
                .proxy(proxy.configuration())
                .build();

            var ex = assertThrows(Exception.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

            assertThat(proxy.accepted(), hasItem(startsWith("POST http://localhost:" + origin.port())));
            assertThat(String.valueOf(ex.getMessage()), not(containsString("HTTP proxy")));
        } finally {
            origin.stop();
        }
    }

    // A proxy refusing the CONNECT (e.g. a Squid ACL) must be named, not surfaced as a bare service error.
    @Test
    void httpsEndpoint_connectRefusedByProxy_namesTheProxy() throws Exception {
        try (var proxy = new TestProxy().refuseConnectWith(403)) {
            var task = applyGeminiDbConfig(GetItem.builder())
                .endpoint(Property.ofValue("https://localhost:9"))
                .key(Property.ofValue(Map.of("id", IdUtils.create())))
                .proxy(proxy.configuration())
                .build();

            var ex = assertThrows(Exception.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

            assertThat(ex.getMessage(), containsString("HTTP proxy localhost:" + proxy.port()));
            assertThat(ex.getMessage(), containsString("403"));
        }
    }

    // TLS verification fails after the tunnel is up (WireMock's self-signed certificate is not trusted),
    // so the assertion stops at the CONNECT: Apache must have answered the 407 on the tunnel itself,
    // which HttpURLConnection never does.
    @Test
    void httpsEndpoint_connectIsAuthenticated() throws Exception {
        var origin = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort().dynamicHttpsPort());
        origin.start();
        try (var proxy = new TestProxy()) {
            var task = applyGeminiDbConfig(GetItem.builder())
                .endpoint(Property.ofValue("https://localhost:" + origin.httpsPort()))
                .key(Property.ofValue(Map.of("id", IdUtils.create())))
                .proxy(proxy.configuration())
                .build();

            var ex = assertThrows(Exception.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

            assertThat(proxy.accepted(), hasItem("CONNECT localhost:" + origin.httpsPort()));
            assertThat(proxy.rejections(), hasItem(startsWith("CONNECT localhost:" + origin.httpsPort())));
            assertThat(String.valueOf(ex.getMessage()), not(startsWith("407")));
        } finally {
            origin.stop();
        }
    }
}
