package io.kestra.plugin.huawei.dataarts;

import io.kestra.plugin.huawei.ConnectionUtils.HuaweiProxy;
import jakarta.annotation.Nullable;
import okhttp3.Credentials;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * Minimal OkHttp transport for the hand-signed DataArts calls.
 *
 * <p>OkHttp rather than the JDK {@code HttpClient}: DataArts endpoints are always HTTPS, and the JDK
 * refuses Basic proxy authentication on an HTTPS tunnel unless the JVM-wide property
 * {@code jdk.http.auth.tunneling.disabledSchemes} is changed, which is not acceptable in a shared worker.
 * OkHttp is already on the classpath through {@code huaweicloud-sdk-core}.
 *
 * <p>One instance per task run; {@link #close()} releases its threads and pooled connections.
 */
public final class DataArtsHttpClient implements AutoCloseable {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration CALL_TIMEOUT = Duration.ofSeconds(30);
    private static final int PROXY_AUTH_REQUIRED = 407;

    /** Status code and body of a completed call; any HTTP status is returned, never thrown. */
    public record Response(int statusCode, String body) {
    }

    private final OkHttpClient client;
    @Nullable
    private final HuaweiProxy proxy;

    DataArtsHttpClient(@Nullable HuaweiProxy proxy) {
        this.proxy = proxy;

        var builder = new OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT)
            .callTimeout(CALL_TIMEOUT);

        if (proxy != null) {
            builder.proxy(new Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved(proxy.host(), proxy.port())));
            if (proxy.username() != null) {
                var credentials = Credentials.basic(proxy.username(), proxy.password(), StandardCharsets.UTF_8);
                // Gives up after one rejected attempt so wrong credentials fail fast instead of looping.
                builder.proxyAuthenticator((route, response) ->
                    response.request().header("Proxy-Authorization") != null
                        ? null
                        : response.request().newBuilder().header("Proxy-Authorization", credentials).build());
            }
        }
        this.client = builder.build();
    }

    /**
     * Sends a request and returns the response whatever its status, except a proxy 407 which is
     * reported as a {@link ProxyAuthenticationException} naming the proxy.
     */
    Response send(String method, String url, Map<String, String> headers, @Nullable String body) throws IOException {
        var request = new Request.Builder().url(url);
        headers.forEach(request::header);

        // Content-Type is set explicitly through the headers; the body deliberately carries no media type
        // so OkHttp neither adds nor rewrites it.
        var requestBody = body != null ? RequestBody.create(body, null)
            : ("GET".equals(method) ? null : RequestBody.create("", null));
        request.method(method, requestBody);

        try (var response = client.newCall(request.build()).execute()) {
            if (response.code() == PROXY_AUTH_REQUIRED && proxy != null) {
                throw new ProxyAuthenticationException(
                    "HTTP proxy " + proxy.address() + " rejected the proxy credentials (HTTP 407) — " +
                        "check proxy.username and proxy.password");
            }
            var responseBody = response.body();
            return new Response(response.code(), responseBody == null ? "" : responseBody.string());
        }
    }

    @Nullable
    HuaweiProxy proxy() {
        return proxy;
    }

    @Override
    public void close() {
        client.dispatcher().executorService().shutdown();
        client.connectionPool().evictAll();
    }

    /** A 407 from the configured proxy, distinct from an {@link IOException} so it is not misreported as an unreachable endpoint. */
    static final class ProxyAuthenticationException extends IllegalStateException {
        ProxyAuthenticationException(String message) {
            super(message);
        }
    }
}
