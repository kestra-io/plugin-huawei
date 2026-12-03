package io.kestra.plugin.huawei.obs;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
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

import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Runs without an OBS/RustFS server: WireMock plays OBS, and the proxy sits in front of it. */
@KestraTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class ObsProxyTest {

    private static final String BUCKET = "proxy-bucket";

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
        wireMock.stubFor(get(urlPathEqualTo("/" + BUCKET))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/xml")
                .withBody("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
                      <Name>proxy-bucket</Name><Prefix></Prefix><Marker></Marker><MaxKeys>1000</MaxKeys>
                      <IsTruncated>false</IsTruncated>
                      <Contents><Key>a.csv</Key><LastModified>2024-01-01T00:00:00.000Z</LastModified>
                        <ETag>"abc"</ETag><Size>3</Size><StorageClass>STANDARD</StorageClass></Contents>
                    </ListBucketResult>
                    """)));
    }

    @AfterAll
    void stopWireMock() {
        wireMock.stop();
    }

    private List.ListBuilder<?, ?> list() {
        return List.builder()
            .accessKeyId(Property.ofValue("FAKEACCESSKEY0001"))
            .secretAccessKey(Property.ofValue("fakeSecretKey0001fakeSecretKey001"))
            .endpointOverride(Property.ofValue("http://localhost:" + wireMock.port()))
            .pathStyleAccess(Property.ofValue(true))
            .authType(Property.ofValue(AuthType.V2))
            .bucket(Property.ofValue(BUCKET));
    }

    @Test
    void list_throughAuthenticatedProxy_succeeds() throws Exception {
        try (var proxy = new TestProxy()) {
            var output = list().proxy(proxy.configuration()).build()
                .run(runContextFactory.of(Collections.emptyMap()));

            assertThat(output.getObjects(), hasSize(1));
            assertThat(proxy.accepted(), hasItem(startsWith("GET http://localhost:" + wireMock.port() + "/" + BUCKET)));
        }
    }

    @Test
    void list_withoutProxy_doesNotUseOne() throws Exception {
        try (var proxy = new TestProxy()) {
            var output = list().build().run(runContextFactory.of(Collections.emptyMap()));

            assertThat(output.getObjects(), hasSize(1));
            assertThat(proxy.accepted(), empty());
        }
    }

    @Test
    void list_withWrongProxyCredentials_failsWithoutReachingObs() throws Exception {
        try (var proxy = new TestProxy()) {
            var task = list().proxy(proxy.configuration(TestProxy.USERNAME, "wrong")).build();

            assertThrows(Exception.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

            assertThat(proxy.accepted(), empty());
            assertThat(wireMock.getAllServeEvents(), empty());
        }
    }

    @Test
    void upload_largeFile_throughAuthenticatedProxy_bodyIsReplayedAfter407() throws Exception {
        var bytes = new byte[2 * 1024 * 1024];
        new Random(7).nextBytes(bytes);
        wireMock.stubFor(WireMock.put(urlPathEqualTo("/" + BUCKET + "/big.bin"))
            .willReturn(aResponse().withStatus(200).withHeader("ETag", "\"abc\"")));

        var runContext = runContextFactory.of(Collections.emptyMap());
        var uri = runContext.storage().putFile(new ByteArrayInputStream(bytes), "big.bin");

        try (var proxy = new TestProxy()) {
            Upload.builder()
                .accessKeyId(Property.ofValue("FAKEACCESSKEY0001"))
                .secretAccessKey(Property.ofValue("fakeSecretKey0001fakeSecretKey001"))
                .endpointOverride(Property.ofValue("http://localhost:" + wireMock.port()))
                .pathStyleAccess(Property.ofValue(true))
                .authType(Property.ofValue(AuthType.V2))
                .bucket(Property.ofValue(BUCKET))
                .from(Property.ofValue(uri.toString()))
                .key(Property.ofValue("big.bin"))
                .proxy(proxy.configuration())
                .build()
                .run(runContext);

            assertThat(proxy.rejections(), hasSize(1));
            assertThat(proxy.accepted(), hasItem(startsWith("PUT http://localhost:" + wireMock.port() + "/" + BUCKET + "/big.bin")));
        }
        var received = wireMock.findAll(WireMock.putRequestedFor(urlPathEqualTo("/" + BUCKET + "/big.bin")));
        assertThat(received, hasSize(1));
        assertThat(Arrays.equals(received.getFirst().getBody(), bytes), is(true));
    }
}
