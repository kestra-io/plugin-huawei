package io.kestra.plugin.huawei.obs;

import io.kestra.core.models.property.Property;
import io.kestra.core.utils.IdUtils;
import io.kestra.plugin.huawei.TestProxy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.empty;

/**
 * OBS calls that carry a body, through an authenticated proxy, against the real S3-compatible server. On plain HTTP the
 * OBS SDK only sends the proxy credentials after the 407, so the request must be replayable.
 */
@EnabledIfEnvironmentVariable(named = "OBS_TESTS", matches = "true")
@Timeout(value = 120, unit = TimeUnit.SECONDS)
class ObsProxyBodyTest extends AbstractObsTest {

    @Test
    void upload_largeFile_throughAuthenticatedProxy_objectExists() throws Exception {
        // larger than the SDK's replay buffer, so only a file-backed body can be re-sent after the 407
        var bytes = new byte[5 * 1024 * 1024];
        new Random(42).nextBytes(bytes);
        var key = key(IdUtils.create() + "/big.bin");

        var runContext = runContextFactory.of(Collections.emptyMap());
        var storageUri = runContext.storage().putFile(new ByteArrayInputStream(bytes), "big.bin");

        try (var proxy = new TestProxy()) {
            var output = applyObsConfig(Upload.builder())
                .bucket(Property.ofValue(testBucket))
                .from(Property.ofValue(storageUri.toString()))
                .key(Property.ofValue(key))
                .proxy(proxy.configuration())
                .build()
                .run(runContext);

            assertThat(output.getETag(), not(equalTo(null)));
            assertThat(proxy.accepted().isEmpty(), is(false));
        }

        var actual = rawClient.getObject(testBucket, key).getObjectContent().readAllBytes();
        assertThat(actual.length, equalTo(bytes.length));
        assertThat(Arrays.equals(actual, bytes), is(true));
    }

    @Test
    void copy_throughAuthenticatedProxy_destinationExists() throws Exception {
        var src = key(IdUtils.create() + "/src.txt");
        var dst = key(IdUtils.create() + "/dst.txt");
        seedObject(src, "copy through proxy", "text/plain");

        try (var proxy = new TestProxy()) {
            applyObsConfig(Copy.builder())
                .from(Copy.CopyObjectFrom.builder().bucket(Property.ofValue(testBucket)).key(Property.ofValue(src)).build())
                .to(Copy.CopyObjectTo.builder().bucket(Property.ofValue(testBucket)).key(Property.ofValue(dst)).build())
                .proxy(proxy.configuration())
                .build()
                .run(runContextFactory.of(Collections.emptyMap()));

            assertThat(proxy.accepted().isEmpty(), is(false));
        }

        var copied = rawClient.getObject(testBucket, dst).getObjectContent().readAllBytes();
        assertThat(new String(copied, StandardCharsets.UTF_8), equalTo("copy through proxy"));
    }

    @Test
    void deleteList_throughAuthenticatedProxy_batchDeleteSucceeds() throws Exception {
        var prefix = key(IdUtils.create() + "/del/");
        seedObject(prefix + "a.csv", "a", "text/csv");
        seedObject(prefix + "b.csv", "b", "text/csv");

        try (var proxy = new TestProxy()) {
            var output = applyObsConfig(DeleteList.builder())
                .bucket(Property.ofValue(testBucket))
                .prefix(Property.ofValue(prefix))
                .proxy(proxy.configuration())
                .build()
                .run(runContextFactory.of(Collections.emptyMap()));

            assertThat(output.getCount(), equalTo(2L));
            assertThat(proxy.accepted(), not(empty()));
        }

        assertThat(rawClient.doesObjectExist(testBucket, prefix + "a.csv"), is(false));
        assertThat(rawClient.doesObjectExist(testBucket, prefix + "b.csv"), is(false));
    }
}
