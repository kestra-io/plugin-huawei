package io.kestra.plugin.huawei.dataarts;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import io.kestra.core.http.client.configurations.ProxyConfiguration;
import io.kestra.core.junit.annotations.KestraTest;
import io.kestra.core.models.property.Property;
import io.kestra.core.runners.RunContextFactory;
import io.kestra.plugin.huawei.ConnectionUtils.HuaweiProxy;
import io.kestra.plugin.huawei.TestProxy;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.Proxy;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.Collections;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Proxy behaviour of the OkHttp transport. The routes/signing/encoding rules themselves are covered by
 * {@link DataArtsTasksTest}, which runs on the same transport.
 */
@KestraTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class DataArtsProxyTest {

    private static final String PROJECT_ID = "test-project-123";
    private static final String RUN_NAME = "kestra_proxy_run_0001";
    private static final String SUPPLEMENT_PATH = "/v2/" + PROJECT_ID + "/factory/supplement-data";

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
        wireMock.stubFor(post(urlPathEqualTo(SUPPLEMENT_PATH)).willReturn(aResponse().withStatus(204)));
        wireMock.stubFor(get(urlPathEqualTo(SUPPLEMENT_PATH))
            .withQueryParam("name", WireMock.equalTo(RUN_NAME))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {"total": 1, "rows": [{"name": "%s", "status": "SUCCESS", "job_list": ["job"]}]}
                    """.formatted(RUN_NAME))));
        wireMock.stubFor(post(urlPathEqualTo(SUPPLEMENT_PATH + "/" + RUN_NAME + "/stop"))
            .willReturn(aResponse().withStatus(204)));
    }

    @AfterAll
    void stopWireMock() {
        wireMock.stop();
    }

    private StartJobRun.StartJobRunBuilder<?, ?> start(String endpoint, ProxyConfiguration proxy) {
        return StartJobRun.builder()
            .accessKeyId(Property.ofValue("FAKEACCESSKEY0001"))
            .secretAccessKey(Property.ofValue("fakeSecretKey0001fakeSecretKey001"))
            .projectId(Property.ofValue(PROJECT_ID))
            .endpointOverride(Property.ofValue(endpoint))
            .jobName(Property.ofValue("my_etl_job"))
            .runName(Property.ofValue(RUN_NAME))
            .maxDuration(Property.ofValue(Duration.ofSeconds(20)))
            .interval(Property.ofValue(Duration.ofMillis(50)))
            .proxy(proxy);
    }

    @Test
    void startJobRun_throughAuthenticatedProxy_signsAndSendsEverything() throws Exception {
        try (var proxy = new TestProxy()) {
            var output = start("http://localhost:" + wireMock.port(), proxy.configuration()).build()
                .run(runContextFactory.of(Collections.emptyMap()));

            assertThat(output.getRunName(), equalTo(RUN_NAME));
            assertThat(proxy.accepted(), hasItem(startsWith("POST http://localhost:" + wireMock.port() + SUPPLEMENT_PATH)));
            assertThat(proxy.accepted(), hasItem(startsWith("GET http://localhost:" + wireMock.port() + SUPPLEMENT_PATH + "?")));
            // The signing/Content-Type rules survive the transport change through the proxy.
            wireMock.verify(postRequestedFor(urlPathEqualTo(SUPPLEMENT_PATH))
                .withHeader("Content-Type", WireMock.equalTo("application/json"))
                .withHeader("Authorization", WireMock.containing("SDK-HMAC-SHA256 Access=FAKEACCESSKEY0001"))
                .withoutHeader("Proxy-Authorization"));
        }
    }

    @Test
    void stopJobRun_throughAuthenticatedProxy_succeeds() throws Exception {
        try (var proxy = new TestProxy()) {
            var output = StopJobRun.builder()
                .accessKeyId(Property.ofValue("FAKEACCESSKEY0001"))
                .secretAccessKey(Property.ofValue("fakeSecretKey0001fakeSecretKey001"))
                .projectId(Property.ofValue(PROJECT_ID))
                .endpointOverride(Property.ofValue("http://localhost:" + wireMock.port()))
                .runName(Property.ofValue(RUN_NAME))
                .wait(Property.ofValue(false))
                .proxy(proxy.configuration())
                .build()
                .run(runContextFactory.of(Collections.emptyMap()));

            assertThat(output.getRunName(), equalTo(RUN_NAME));
            assertThat(proxy.accepted(), hasItem(startsWith("POST http://localhost:" + wireMock.port() + SUPPLEMENT_PATH + "/" + RUN_NAME + "/stop")));
        }
    }

    // kill() builds its own client for the best-effort stop, so it must go through the proxy as well.
    @Test
    void startJobRun_kill_stopsTheRunThroughTheProxy() throws Exception {
        wireMock.stubFor(get(urlPathEqualTo(SUPPLEMENT_PATH))
            .withQueryParam("name", WireMock.equalTo(RUN_NAME))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {"total": 1, "rows": [{"name": "%s", "status": "RUNNING", "job_list": ["job"]}]}
                    """.formatted(RUN_NAME))));
        var stopRequest = startsWith("POST http://localhost:" + wireMock.port() + SUPPLEMENT_PATH + "/" + RUN_NAME + "/stop");

        var executor = Executors.newSingleThreadExecutor();
        try (var proxy = new TestProxy()) {
            var task = start("http://localhost:" + wireMock.port(), proxy.configuration()).build();
            var running = executor.submit(() -> task.run(runContextFactory.of(Collections.emptyMap())));

            // the run is created and polled (RUNNING) once a GET went through the proxy
            var deadline = System.currentTimeMillis() + 15_000;
            while (proxy.accepted().stream().noneMatch(a -> a.startsWith("GET ")) && System.currentTimeMillis() < deadline) {
                Thread.sleep(50);
            }
            assertThat(proxy.accepted(), hasItem(startsWith("GET ")));

            task.kill();

            assertThat(proxy.accepted(), hasItem(stopRequest));
            running.cancel(true);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void startJobRun_withoutProxy_doesNotUseOne() throws Exception {
        try (var proxy = new TestProxy()) {
            start("http://localhost:" + wireMock.port(), null).build()
                .run(runContextFactory.of(Collections.emptyMap()));

            assertThat(proxy.accepted(), empty());
            assertThat(proxy.rejections(), empty());
        }
    }

    @Test
    void wrongProxyCredentials_failFastNamingTheProxyAndNotThePassword() throws Exception {
        try (var proxy = new TestProxy()) {
            var task = start("http://localhost:" + wireMock.port(), proxy.configuration(TestProxy.USERNAME, "wrong-pass-9999")).build();

            var ex = assertThrows(IllegalStateException.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

            assertThat(ex.getMessage(), containsString("localhost:" + proxy.port()));
            assertThat(ex.getMessage(), containsString("407"));
            assertThat(ex.getMessage(), not(containsString("wrong-pass-9999")));
            assertThat(proxy.accepted(), empty());
            assertThat(wireMock.getAllServeEvents(), empty());
        }
    }

    @Test
    void credentialsWithSpecialAndNonAsciiCharacters_areSentAsUtf8Basic() throws Exception {
        var password = "p@ss:wörd/ü";
        try (var proxy = new TestProxy("us:er", password)) {
            var output = start("http://localhost:" + wireMock.port(), proxy.configuration("us:er", password)).build()
                .run(runContextFactory.of(Collections.emptyMap()));

            assertThat(output.getRunName(), equalTo(RUN_NAME));
            assertThat(proxy.accepted().isEmpty(), equalTo(false));
        }
    }

    @Test
    void unreachableProxy_errorNamesTheProxyAddress() throws Exception {
        int deadPort;
        try (var socket = new ServerSocket(0)) {
            deadPort = socket.getLocalPort();
        }
        var proxy = ProxyConfiguration.builder()
            .type(Property.ofValue(Proxy.Type.HTTP))
            .address(Property.ofValue("localhost"))
            .port(Property.ofValue(deadPort))
            .build();
        var task = start("http://localhost:" + wireMock.port(), proxy).build();

        var ex = assertThrows(IOException.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

        assertThat(ex.getMessage(), containsString("through HTTP proxy localhost:" + deadPort));
    }

    // TLS verification fails once the tunnel is up (WireMock's self-signed certificate is not trusted), so the
    // assertion stops at the CONNECT, which OkHttp authenticates preemptively.
    @Test
    void httpsEndpoint_connectIsAuthenticated() throws Exception {
        try (var proxy = new TestProxy()) {
            var endpoint = "https://localhost:" + wireMock.httpsPort();
            var task = start(endpoint, proxy.configuration()).build();

            var ex = assertThrows(IOException.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

            assertThat(proxy.accepted(), hasItem("CONNECT localhost:" + wireMock.httpsPort()));
            assertThat(ex.getMessage(), containsString("through HTTP proxy localhost:" + proxy.port()));
            // "HTTP 407" rather than "407": a random port number can contain the latter
            assertThat(ex.getMessage(), not(containsString("HTTP 407")));
        }
    }

    // On a CONNECT the authenticator used to return null, so OkHttp threw a generic "Failed to authenticate
    // with proxy" that DataArts then reported as an unreachable endpoint.
    @Test
    void wrongProxyCredentials_onHttpsEndpoint_reportTheProxyCredentialsHint() throws Exception {
        try (var proxy = new TestProxy()) {
            var task = start("https://localhost:" + wireMock.httpsPort(), proxy.configuration(TestProxy.USERNAME, "wrong-pass-9999")).build();

            var ex = assertThrows(IllegalStateException.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

            assertThat(ex.getMessage(), containsString("localhost:" + proxy.port()));
            assertThat(ex.getMessage(), containsString("HTTP 407"));
            assertThat(ex.getMessage(), containsString("proxy.username and proxy.password"));
            assertThat(ex.getMessage(), not(containsString("wrong-pass-9999")));
            assertThat(proxy.accepted(), empty());
        }
    }

    @Test
    void authenticator_neverAnswersATargetChallengeInsideTheTlsTunnel() throws Exception {
        var authenticator = DataArtsHttpClient.proxyAuthenticator(new HuaweiProxy("proxy.local", 3128, "user", "secret"));
        var inner = new okhttp3.Request.Builder().url("https://example.com/x").build();

        assertThat(authenticator.authenticate(null, challenge(inner)), nullValue());
    }

    @Test
    void authenticator_answersConnectOnceThenFailsWithoutThePassword() throws Exception {
        var authenticator = DataArtsHttpClient.proxyAuthenticator(new HuaweiProxy("proxy.local", 3128, "user", "secret"));
        var connect = new okhttp3.Request.Builder().url("https://example.com/x").method("CONNECT", null).build();

        var retry = authenticator.authenticate(null, challenge(connect));
        assertThat(retry.header("Proxy-Authorization"), equalTo(okhttp3.Credentials.basic("user", "secret", java.nio.charset.StandardCharsets.UTF_8)));

        var ex = assertThrows(IOException.class, () -> authenticator.authenticate(null, challenge(retry)));
        assertThat(ex.getMessage(), containsString("proxy.local:3128"));
        assertThat(ex.getMessage(), not(containsString("secret")));
    }

    // A proxy host with several addresses, the first one down: the auth failure on the second route must not be
    // buried under the first route's connect error, and good credentials must still reach the second address.
    @Test
    void multiAddressProxyHost_wrongCredentials_onHttps_reportTheProxyCredentialsHint() throws Exception {
        try (var proxy = new TestProxy();
             var client = new DataArtsHttpClient(new HuaweiProxy(MULTI_ADDRESS_HOST, proxy.port(), TestProxy.USERNAME, "wrong-pass-9999"), builder -> builder.dns(firstAddressDown()))) {
            var ex = assertThrows(DataArtsHttpClient.ProxyAuthenticationException.class,
                () -> client.send("GET", "https://localhost:" + wireMock.httpsPort() + SUPPLEMENT_PATH, Collections.emptyMap(), null));

            assertThat(ex.getMessage(), containsString(MULTI_ADDRESS_HOST + ":" + proxy.port()));
            assertThat(ex.getMessage(), containsString("proxy.username and proxy.password"));
            assertThat(ex.getMessage(), not(containsString("wrong-pass-9999")));
            assertThat(proxy.accepted(), empty());
        }
    }

    @Test
    void multiAddressProxyHost_firstAddressDown_fallsBackToTheNextOne() throws Exception {
        try (var proxy = new TestProxy();
             var client = new DataArtsHttpClient(new HuaweiProxy(MULTI_ADDRESS_HOST, proxy.port(), TestProxy.USERNAME, TestProxy.PASSWORD), builder -> builder.dns(firstAddressDown()))) {
            var response = client.send("GET", "http://localhost:" + wireMock.port() + SUPPLEMENT_PATH + "?name=" + RUN_NAME, Collections.emptyMap(), null);

            assertThat(response.statusCode(), equalTo(200));
            assertThat(proxy.accepted(), hasItem(startsWith("GET http://localhost:" + wireMock.port() + SUPPLEMENT_PATH)));
        }
    }

    // A 3xx is returned as-is: OkHttp would otherwise copy Proxy-Authorization onto the redirected request.
    @Test
    void redirectToHttps_isNotFollowed_andNeverLeaksTheProxyPassword() throws Exception {
        wireMock.stubFor(get(urlPathEqualTo("/redirect")).willReturn(aResponse()
            .withStatus(302)
            .withHeader("Location", "https://localhost:" + wireMock.httpsPort() + "/leak")));
        try (var proxy = new TestProxy();
             var client = new DataArtsHttpClient(new HuaweiProxy("localhost", proxy.port(), TestProxy.USERNAME, TestProxy.PASSWORD),
                 DataArtsProxyTest::trustEverything)) {
            var response = client.send("GET", "http://localhost:" + wireMock.port() + "/redirect", Collections.emptyMap(), null);

            assertThat(response.statusCode(), equalTo(302));
            assertThat(wireMock.findAll(com.github.tomakehurst.wiremock.matching.RequestPatternBuilder.allRequests().withHeader("Proxy-Authorization", WireMock.matching(".+"))), empty());
            assertThat(wireMock.findAll(WireMock.getRequestedFor(urlPathEqualTo("/leak"))), empty());
        }
    }

    // The target's own 407 inside the TLS tunnel is not a proxy failure.
    @Test
    void httpsTarget407_isReturnedAsAnOrdinaryResponse() throws Exception {
        wireMock.stubFor(get(urlPathEqualTo("/target-407")).willReturn(aResponse().withStatus(407)));
        try (var proxy = new TestProxy();
             var client = new DataArtsHttpClient(new HuaweiProxy("localhost", proxy.port(), TestProxy.USERNAME, TestProxy.PASSWORD),
                 DataArtsProxyTest::trustEverything)) {
            var response = client.send("GET", "https://localhost:" + wireMock.httpsPort() + "/target-407", Collections.emptyMap(), null);

            assertThat(response.statusCode(), equalTo(407));
            assertThat(proxy.accepted(), hasItem("CONNECT localhost:" + wireMock.httpsPort()));
        }
    }

    @Test
    void proxyRequiringAuth_withoutUsername_onHttp_saysAuthenticationIsRequired() throws Exception {
        try (var proxy = new TestProxy();
             var client = new DataArtsHttpClient(new HuaweiProxy("localhost", proxy.port(), null, null))) {
            var ex = assertThrows(DataArtsHttpClient.ProxyAuthenticationException.class,
                () -> client.send("GET", "http://localhost:" + wireMock.port() + SUPPLEMENT_PATH, Collections.emptyMap(), null));

            assertThat(ex.getMessage(), containsString("localhost:" + proxy.port()));
            assertThat(ex.getMessage(), containsString("requires authentication"));
            assertThat(ex.getMessage(), containsString("proxy.username and proxy.password"));
            assertThat(proxy.accepted(), empty());
        }
    }

    @Test
    void proxyRequiringAuth_withoutUsername_onHttps_saysAuthenticationIsRequired() throws Exception {
        try (var proxy = new TestProxy();
             var client = new DataArtsHttpClient(new HuaweiProxy("localhost", proxy.port(), null, null))) {
            var ex = assertThrows(DataArtsHttpClient.ProxyAuthenticationException.class,
                () -> client.send("GET", "https://localhost:" + wireMock.httpsPort() + SUPPLEMENT_PATH, Collections.emptyMap(), null));

            assertThat(ex.getMessage(), containsString("localhost:" + proxy.port()));
            assertThat(ex.getMessage(), containsString("requires authentication"));
            assertThat(ex.getMessage(), not(containsString("Cannot reach")));
            assertThat(proxy.accepted(), empty());
        }
    }

    private static void trustEverything(okhttp3.OkHttpClient.Builder builder) {
        try {
            var trustManager = new javax.net.ssl.X509TrustManager() {
                @Override
                public void checkClientTrusted(java.security.cert.X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(java.security.cert.X509Certificate[] chain, String authType) {
                }

                @Override
                public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                    return new java.security.cert.X509Certificate[0];
                }
            };
            var context = javax.net.ssl.SSLContext.getInstance("TLS");
            context.init(null, new javax.net.ssl.TrustManager[]{trustManager}, null);
            builder.sslSocketFactory(context.getSocketFactory(), trustManager).hostnameVerifier((host, session) -> true);
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final String MULTI_ADDRESS_HOST = "multi-address-proxy.test";

    /** ::1 refuses, or is unreachable without IPv6, quickly on Linux and macOS (TestProxy binds 127.0.0.1 only); 127.0.0.1 is the proxy. */
    private static okhttp3.Dns firstAddressDown() {
        return hostname -> {
            if (!MULTI_ADDRESS_HOST.equals(hostname)) {
                return okhttp3.Dns.SYSTEM.lookup(hostname);
            }
            try {
                return java.util.List.of(
                    java.net.InetAddress.getByAddress(hostname, new byte[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1}),
                    java.net.InetAddress.getByAddress(hostname, new byte[]{127, 0, 0, 1}));
            } catch (java.net.UnknownHostException e) {
                throw new IllegalStateException(e);
            }
        };
    }

    private static okhttp3.Response challenge(okhttp3.Request request) {
        return new okhttp3.Response.Builder()
            .request(request)
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .code(407)
            .message("Proxy Authentication Required")
            .build();
    }
}
