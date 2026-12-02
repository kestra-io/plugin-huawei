package io.kestra.plugin.huawei.ces;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import io.kestra.core.junit.annotations.KestraTest;
import io.kestra.core.models.property.Property;
import io.kestra.core.runners.RunContextFactory;
import io.kestra.plugin.huawei.TestProxy;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.Timeout;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Covers the Huawei SDK transport (CES stands for every `withHttpConfig` site). */
@KestraTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class CesProxyTest {

    private static final String PROJECT_ID = "test-project-abc123";

    private WireMockServer wireMock;

    @Inject
    RunContextFactory runContextFactory;

    @BeforeAll
    void startWireMock() {
        wireMock = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort().dynamicHttpsPort());
        wireMock.start();
    }

    @BeforeEach
    void resetStubs() {
        wireMock.resetAll();
        wireMock.stubFor(get(urlMatching(".*/metric-data.*"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {"metric_name": "cpu_util", "datapoints": [{"average": 55.0, "timestamp": 1000, "unit": "%"}]}
                    """)));
    }

    @AfterAll
    void stopWireMock() {
        wireMock.stop();
    }

    private Query.QueryBuilder<?, ?> query() {
        return Query.builder()
            .accessKeyId(Property.ofValue("FAKEACCESSKEY0001"))
            .secretAccessKey(Property.ofValue("fakeSecretKey0001fakeSecretKey001"))
            .projectId(Property.ofValue(PROJECT_ID))
            .endpointOverride(Property.ofValue("http://localhost:" + wireMock.port()))
            .namespace(Property.ofValue("SYS.ECS"))
            .metricName(Property.ofValue("cpu_util"))
            .dimensions(Property.ofValue(List.of(
                Dimension.builder().name(Property.ofValue("instance_id")).value(Property.ofValue("abc123")).build())));
    }

    // The Huawei SDK answers the proxy's 407 only preemptively, on an HTTPS CONNECT (every real Huawei
    // endpoint). TLS verification then fails because WireMock's certificate is not trusted, so the assertion
    // stops at the authenticated CONNECT.
    @Test
    void query_throughAuthenticatedProxy_sendsAuthenticatedConnect() throws Exception {
        try (var proxy = new TestProxy()) {
            var task = query()
                .endpointOverride(Property.ofValue("https://localhost:" + wireMock.httpsPort()))
                .proxy(proxy.configuration())
                .build();

            assertThrows(Exception.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

            assertThat(proxy.accepted(), hasItem("CONNECT localhost:" + wireMock.httpsPort()));
            assertThat(proxy.rejections(), empty());
        }
    }

    @Test
    void query_withoutProxy_doesNotUseOne() throws Exception {
        try (var proxy = new TestProxy()) {
            query().build().run(runContextFactory.of(Collections.emptyMap()));

            assertThat(proxy.accepted(), empty());
            assertThat(proxy.rejections(), empty());
        }
    }

    @Test
    void query_withWrongProxyCredentials_failsWithoutLeakingThePassword() throws Exception {
        try (var proxy = new TestProxy()) {
            var task = query()
                .endpointOverride(Property.ofValue("https://localhost:" + wireMock.httpsPort()))
                .proxy(proxy.configuration(TestProxy.USERNAME, "wrong-pass-9999"))
                .build();

            var ex = assertThrows(Exception.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

            assertThat(proxy.accepted(), empty());
            assertThat(wireMock.getAllServeEvents(), empty());
            assertThat(stackText(ex), not(containsString("wrong-pass-9999")));
        }
    }

    private static String stackText(Throwable t) {
        var sb = new StringBuilder();
        for (var c = t; c != null; c = c.getCause()) {
            sb.append(c).append('\n');
        }
        return sb.toString();
    }
}
