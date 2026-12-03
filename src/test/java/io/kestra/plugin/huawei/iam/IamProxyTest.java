package io.kestra.plugin.huawei.iam;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import io.kestra.core.junit.annotations.KestraTest;
import io.kestra.core.models.property.Property;
import io.kestra.core.runners.RunContextFactory;
import io.kestra.plugin.huawei.TemporaryCredentialsConfig;
import io.kestra.plugin.huawei.TestProxy;
import io.kestra.plugin.huawei.iam.GetTemporaryCredentials.AuthMethod;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.Timeout;

import java.util.Collections;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The inline `temporaryCredentials` exchange and `GetTemporaryCredentials` must use the proxy for both IAM calls. */
@KestraTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class IamProxyTest {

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
        wireMock.stubFor(post(urlPathEqualTo("/v3.0/OS-CREDENTIAL/securitytokens"))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json;charset=UTF-8")
                .withBody("""
                    {"credential": {"access": "TEMPAK", "secret": "tempsk", "securitytoken": "tempsts",
                      "expires_at": "2099-06-01T00:00:00.000000Z"}}
                    """)));
        wireMock.stubFor(post(urlPathEqualTo("/v3/auth/tokens"))
            .willReturn(aResponse()
                .withStatus(201)
                .withHeader("Content-Type", "application/json;charset=UTF-8")
                .withHeader("X-Subject-Token", "iam-token")
                .withBody("{\"token\": {\"methods\": [\"password\"]}}")));
    }

    @AfterAll
    void stopWireMock() {
        wireMock.stop();
    }

    private String wireMockUrl() {
        return "http://localhost:" + wireMock.port();
    }

    // The Huawei SDK answers the proxy's 407 only preemptively, on an HTTPS CONNECT (every real IAM endpoint).
    // TLS verification then fails because WireMock's certificate is not trusted, so each test asserts the
    // authenticated CONNECT and stops there.
    private String wireMockHttpsUrl() {
        return "https://localhost:" + wireMock.httpsPort();
    }

    @Test
    void getTemporaryCredentials_passwordMethod_loginGoesThroughProxy() throws Exception {
        try (var proxy = new TestProxy()) {
            var task = GetTemporaryCredentials.builder()
                .id("temp-creds")
                .type(GetTemporaryCredentials.class.getName())
                .region(Property.ofValue("eu-west-101"))
                .authMethod(Property.ofValue(AuthMethod.PASSWORD))
                .username(Property.ofValue("iam-user"))
                .password(Property.ofValue("iam-password"))
                .domainName(Property.ofValue("my-domain"))
                .proxy(proxy.configuration())
                .build();

            var ex = assertThrows(Exception.class,
                () -> task.run(runContextFactory.of(Collections.emptyMap()), wireMockHttpsUrl()));

            assertThat(proxy.accepted(), hasItem("CONNECT localhost:" + wireMock.httpsPort()));
            assertThat(String.valueOf(ex.getMessage()), not(containsString("iam-password")));
        }
    }

    @Test
    void getTemporaryCredentials_tokenMethod_stsExchangeGoesThroughProxy() throws Exception {
        try (var proxy = new TestProxy()) {
            var task = GetTemporaryCredentials.builder()
                .id("temp-creds")
                .type(GetTemporaryCredentials.class.getName())
                .region(Property.ofValue("eu-west-101"))
                .authMethod(Property.ofValue(AuthMethod.TOKEN))
                .token(Property.ofValue("existing-iam-token"))
                .proxy(proxy.configuration())
                .build();

            assertThrows(Exception.class,
                () -> task.run(runContextFactory.of(Collections.emptyMap()), wireMockHttpsUrl()));

            assertThat(proxy.accepted(), hasItem("CONNECT localhost:" + wireMock.httpsPort()));
        }
    }

    @Test
    void connectionLayer_temporaryCredentials_exchangeGoesThroughProxy() throws Exception {
        try (var proxy = new TestProxy()) {
            var task = io.kestra.plugin.huawei.obs.List.builder()
                .region(Property.ofValue("eu-west-101"))
                .temporaryCredentials(Property.ofValue(TemporaryCredentialsConfig.builder()
                    .authMethod(Property.ofValue(AuthMethod.TOKEN))
                    .iamToken(Property.ofValue("existing-iam-token"))
                    .build()))
                .proxy(proxy.configuration())
                .build();

            assertThrows(Exception.class,
                () -> task.huaweiClientConfig(runContextFactory.of(Collections.emptyMap()), wireMockHttpsUrl()));

            assertThat(proxy.accepted(), hasItem("CONNECT localhost:" + wireMock.httpsPort()));
        }
    }

    @Test
    void getTemporaryCredentials_wrongProxyCredentials_neverReachesIam() throws Exception {
        try (var proxy = new TestProxy()) {
            var task = GetTemporaryCredentials.builder()
                .id("temp-creds")
                .type(GetTemporaryCredentials.class.getName())
                .region(Property.ofValue("eu-west-101"))
                .authMethod(Property.ofValue(AuthMethod.TOKEN))
                .token(Property.ofValue("existing-iam-token"))
                .proxy(proxy.configuration(TestProxy.USERNAME, "wrong-pass-9999"))
                .build();

            var ex = assertThrows(Exception.class,
                () -> task.run(runContextFactory.of(Collections.emptyMap()), wireMockHttpsUrl()));

            assertThat(proxy.accepted(), empty());
            assertThat(wireMock.getAllServeEvents(), empty());
            assertThat(String.valueOf(ex.getMessage()), not(containsString("wrong-pass-9999")));
        }
    }
}
