package io.kestra.plugin.huawei;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import io.kestra.core.http.client.configurations.ProxyConfiguration;
import io.kestra.core.junit.annotations.KestraTest;
import io.kestra.core.models.property.Property;
import io.kestra.core.models.tasks.RunnableTask;
import io.kestra.core.models.tasks.common.FetchType;
import io.kestra.core.runners.RunContextFactory;
import io.kestra.plugin.huawei.dis.Consume;
import io.kestra.plugin.huawei.dis.PutRecords;
import io.kestra.plugin.huawei.dli.Query;
import io.kestra.plugin.huawei.eventgrid.PutEvents;
import io.kestra.plugin.huawei.functiongraph.Invoke;
import io.kestra.plugin.huawei.mrs.DeleteCluster;
import io.kestra.plugin.huawei.mrs.JobType;
import io.kestra.plugin.huawei.mrs.SubmitJob;
import io.kestra.plugin.huawei.mrs.models.JobConfig;
import io.kestra.plugin.huawei.rfs.Delete;
import io.kestra.plugin.huawei.smn.Publish;
import io.kestra.plugin.huawei.swr.GetAuthToken;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.Timeout;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Proves the {@code proxy} property reaches the SDK client of every Huawei SDK service (CES has its own
 * {@code CesProxyTest}). The Huawei SDK core answers the proxy's 407 only preemptively, on an HTTPS
 * {@code CONNECT}; WireMock's certificate is not trusted, so each call fails at TLS and the assertion stops at
 * the authenticated {@code CONNECT} the proxy recorded.
 */
@KestraTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class SdkProxyTest {

    private static final String PROJECT_ID = "test-project-abc123";

    private WireMockServer wireMock;

    @Inject
    RunContextFactory runContextFactory;

    @BeforeAll
    void startWireMock() {
        wireMock = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort().dynamicHttpsPort());
        wireMock.start();
    }

    @AfterAll
    void stopWireMock() {
        wireMock.stop();
    }

    private static Property<String> p(String value) {
        return Property.ofValue(value);
    }

    private static Map<String, BiFunction<String, ProxyConfiguration, RunnableTask<?>>> tasks() {
        return Map.ofEntries(
            Map.entry("smn", (ep, px) -> Publish.builder()
                .accessKeyId(p("FAKEACCESSKEY0001")).secretAccessKey(p("fakeSecretKey0001fakeSecretKey001"))
                .projectId(p(PROJECT_ID)).region(p("cn-north-4")).endpointOverride(p(ep)).proxy(px)
                .topicUrn(p("urn:smn:cn-north-4:" + PROJECT_ID + ":t")).message(p("hello")).build()),
            Map.entry("dli", (ep, px) -> Query.builder()
                .accessKeyId(p("FAKEACCESSKEY0001")).secretAccessKey(p("fakeSecretKey0001fakeSecretKey001"))
                .projectId(p(PROJECT_ID)).region(p("cn-north-4")).endpointOverride(p(ep)).proxy(px)
                .sql(p("SELECT 1")).fetchType(Property.ofValue(FetchType.NONE)).build()),
            Map.entry("eventgrid", (ep, px) -> PutEvents.builder()
                .accessKeyId(p("FAKEACCESSKEY0001")).secretAccessKey(p("fakeSecretKey0001fakeSecretKey001"))
                .projectId(p(PROJECT_ID)).region(p("cn-north-4")).endpointOverride(p(ep)).proxy(px)
                .channelId(p("channel-1")).events(List.of(Map.of("source", "kestra", "type", "t"))).build()),
            Map.entry("dis-put", (ep, px) -> PutRecords.builder()
                .accessKeyId(p("FAKEACCESSKEY0001")).secretAccessKey(p("fakeSecretKey0001fakeSecretKey001"))
                .projectId(p(PROJECT_ID)).region(p("cn-north-4")).endpointOverride(p(ep)).proxy(px)
                .streamName(p("s")).from(List.of(Map.of("data", "x", "partitionKey", "k"))).build()),
            Map.entry("dis-consume", (ep, px) -> Consume.builder()
                .accessKeyId(p("FAKEACCESSKEY0001")).secretAccessKey(p("fakeSecretKey0001fakeSecretKey001"))
                .projectId(p(PROJECT_ID)).region(p("cn-north-4")).endpointOverride(p(ep)).proxy(px)
                .streamName(p("s")).maxRecords(Property.ofValue(1)).build()),
            // MRS V1 client (cluster deletion) and V2 client (job submission) are built separately
            Map.entry("mrs-v1", (ep, px) -> DeleteCluster.builder()
                .accessKeyId(p("FAKEACCESSKEY0001")).secretAccessKey(p("fakeSecretKey0001fakeSecretKey001"))
                .projectId(p(PROJECT_ID)).region(p("cn-north-4")).endpointOverride(p(ep)).proxy(px)
                .clusterId(p("cluster-1")).build()),
            Map.entry("mrs-v2", (ep, px) -> SubmitJob.builder()
                .accessKeyId(p("FAKEACCESSKEY0001")).secretAccessKey(p("fakeSecretKey0001fakeSecretKey001"))
                .projectId(p(PROJECT_ID)).region(p("cn-north-4")).endpointOverride(p(ep)).proxy(px)
                .clusterId(p("cluster-1"))
                .job(Property.ofValue(JobConfig.builder()
                    .jobType(Property.ofValue(JobType.MAP_REDUCE)).jobName(p("job")).build()))
                .build()),
            Map.entry("rfs", (ep, px) -> Delete.builder()
                .accessKeyId(p("FAKEACCESSKEY0001")).secretAccessKey(p("fakeSecretKey0001fakeSecretKey001"))
                .projectId(p(PROJECT_ID)).region(p("cn-north-4")).endpointOverride(p(ep)).proxy(px)
                .stackName(p("stack")).build()),
            Map.entry("swr", (ep, px) -> GetAuthToken.builder()
                .accessKeyId(p("FAKEACCESSKEY0001")).secretAccessKey(p("fakeSecretKey0001fakeSecretKey001"))
                .projectId(p(PROJECT_ID)).region(p("cn-north-4")).endpointOverride(p(ep)).proxy(px)
                .build()),
            Map.entry("functiongraph", (ep, px) -> Invoke.builder()
                .accessKeyId(p("FAKEACCESSKEY0001")).secretAccessKey(p("fakeSecretKey0001fakeSecretKey001"))
                .projectId(p(PROJECT_ID)).region(p("cn-north-4")).endpointOverride(p(ep)).proxy(px)
                .functionUrn(p("urn:fss:cn-north-4:" + PROJECT_ID + ":function:default:f:latest")).build())
        );
    }

    @TestFactory
    Stream<DynamicTest> sdkClient_throughAuthenticatedProxy_sendsAuthenticatedConnect() {
        return tasks().entrySet().stream().sorted(Map.Entry.comparingByKey())
            .map(e -> DynamicTest.dynamicTest(e.getKey(), () -> {
                try (var proxy = new TestProxy()) {
                    var task = e.getValue().apply("https://localhost:" + wireMock.httpsPort(), proxy.configuration());

                    var ex = assertThrows(Exception.class, () -> task.run(runContextFactory.of(Collections.emptyMap())));

                    assertThat(e.getKey() + " failed with: " + ex, proxy.accepted(), hasItem("CONNECT localhost:" + wireMock.httpsPort()));
                    assertThat(e.getKey(), proxy.rejections(), empty());
                }
            }));
    }
}
