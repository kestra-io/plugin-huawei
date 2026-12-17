package io.kestra.plugin.huawei.dataarts;

import io.kestra.plugin.huawei.ConnectionUtils.HuaweiProxy;
import jakarta.annotation.Nullable;
import okhttp3.Authenticator;
import okhttp3.Credentials;
import okhttp3.Dns;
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
        this(proxy, Dns.SYSTEM);
    }

    /** {@code dns} resolves the proxy host as well; only tests pass anything but {@link Dns#SYSTEM}. */
    DataArtsHttpClient(@Nullable HuaweiProxy proxy, Dns dns) {
        this.proxy = proxy;

        var builder = new OkHttpClient.Builder()
            .dns(dns)
            .connectTimeout(CONNECT_TIMEOUT)
            .callTimeout(CALL_TIMEOUT);

        if (proxy != null) {
            // Unresolved on purpose: OkHttp then resolves the host itself and falls back to its other addresses
            // when one is down. A rejected credential on one route ends up as a suppressed exception of the
            // first route's failure, which send() digs out (findRejection).
            builder.proxy(new Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved(proxy.host(), proxy.port())));
            if (proxy.username() != null) {
                builder.proxyAuthenticator(proxyAuthenticator(proxy));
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
        } catch (ProxyCredentialsRejectedException e) {
            throw proxyRejected(e);
        } catch (IOException e) {
            // On a multi-address proxy host OkHttp throws the first route's failure and suppresses the others.
            var rejected = findRejection(e);
            if (rejected != null) {
                throw proxyRejected(rejected);
            }
            throw e;
        }
    }

    private ProxyAuthenticationException proxyRejected(ProxyCredentialsRejectedException cause) {
        return new ProxyAuthenticationException(cause.getMessage());
    }

    private static ProxyCredentialsRejectedException findRejection(Throwable t) {
        for (var current = t; current != null; current = current.getCause()) {
            if (current instanceof ProxyCredentialsRejectedException r) {
                return r;
            }
            for (var suppressed : current.getSuppressed()) {
                var found = findRejection(suppressed);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /**
     * Answers proxy challenges only. On an HTTPS target, OkHttp also routes a 407 sent by the <em>target</em>
     * inside the established TLS tunnel here; answering it would hand the proxy credentials to the target.
     * A second challenge on the same request means the credentials were rejected: failing from the
     * authenticator is what surfaces on a CONNECT, where returning {@code null} would only produce
     * OkHttp's generic "Failed to authenticate with proxy" and no 407 response ever reaches the caller.
     */
    static Authenticator proxyAuthenticator(HuaweiProxy proxy) {
        var credentials = Credentials.basic(proxy.username(), proxy.password(), StandardCharsets.UTF_8);
        return (route, response) -> {
            var request = response.request();
            if (request.isHttps() && !"CONNECT".equals(request.method())) {
                return null;
            }
            if (request.header("Proxy-Authorization") != null) {
                throw new ProxyCredentialsRejectedException(proxy);
            }
            return request.newBuilder().header("Proxy-Authorization", credentials).build();
        };
    }

    /** Thrown from the authenticator (which may only throw {@link IOException}); never carries the password. */
    private static final class ProxyCredentialsRejectedException extends IOException {
        ProxyCredentialsRejectedException(HuaweiProxy proxy) {
            super("HTTP proxy " + proxy.address() + " rejected the proxy credentials (HTTP 407) — " +
                "check proxy.username and proxy.password");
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
