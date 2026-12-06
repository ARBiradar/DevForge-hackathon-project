package com.devforge.ingestion;

import org.eclipse.jgit.transport.http.HttpConnection;
import org.eclipse.jgit.transport.http.HttpConnectionFactory;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ProtocolException;
import java.net.Proxy;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * JGit HttpConnectionFactory enforcing per-hop SSRF validation on HTTP redirects
 * and DNS-rebinding defense via pinned validated IP socket connections (DF-SEC-005 / SEC-601..SEC-603).
 */
public class SsrfSafeHttpConnectionFactory implements HttpConnectionFactory {
    private static final int MAX_REDIRECTS = 5;

    private final GitUrlValidator urlValidator;
    private final boolean allowHttpForControlledTests;
    private final Set<Integer> allowedPorts;
    private final String connectOverrideHost;
    private final int connectOverridePort;

    public SsrfSafeHttpConnectionFactory(GitUrlValidator urlValidator) {
        this(urlValidator, false, Set.of(-1, 443), null, -1);
    }

    public SsrfSafeHttpConnectionFactory(
            GitUrlValidator urlValidator,
            boolean allowHttpForControlledTests,
            Set<Integer> allowedPorts,
            String connectOverrideHost,
            int connectOverridePort
    ) {
        this.urlValidator = urlValidator;
        this.allowHttpForControlledTests = allowHttpForControlledTests;
        this.allowedPorts = allowedPorts;
        this.connectOverrideHost = connectOverrideHost;
        this.connectOverridePort = connectOverridePort;
    }

    @Override
    public HttpConnection create(URL url) throws IOException {
        return create(url, Proxy.NO_PROXY);
    }

    @Override
    public HttpConnection create(URL url, Proxy proxy) throws IOException {
        return new SsrfSafeHttpConnection(url);
    }

    public InetAddress validateTargetAndResolvePinnedIp(URL url) throws IOException {
        try {
            URI uri = GitUrlValidator.parseValidatedUri(
                    url.toString(), true, allowHttpForControlledTests, allowedPorts);
            InetAddress[] addrs = urlValidator.resolvePublicAddresses(uri.getHost());
            return addrs[0];
        } catch (IllegalArgumentException ex) {
            throw new IOException("Blocked unsafe remote Git target (SSRF protection): " + ex.getMessage(), ex);
        }
    }

    public HttpURLConnection openValidatedHttpConnection(URL url, int connectTimeoutMs, int readTimeoutMs) throws IOException {
        URL currentUrl = url;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            InetAddress pinnedIp = validateTargetAndResolvePinnedIp(currentUrl);
            URL effectiveUrl = (connectOverrideHost != null && connectOverridePort > 0)
                    ? new URL(currentUrl.getProtocol(), connectOverrideHost, connectOverridePort, currentUrl.getFile())
                    : currentUrl;
            HttpURLConnection conn = (HttpURLConnection) effectiveUrl.openConnection(Proxy.NO_PROXY);
            conn.setInstanceFollowRedirects(false);
            if (connectTimeoutMs > 0) conn.setConnectTimeout(connectTimeoutMs);
            if (readTimeoutMs > 0) conn.setReadTimeout(readTimeoutMs);
            if (conn instanceof HttpsURLConnection httpsConn) {
                httpsConn.setSSLSocketFactory(pinnedSocketFactory(httpsConn.getSSLSocketFactory(), pinnedIp));
            }
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.isBlank()) {
                    throw new IOException("Redirect response missing Location header");
                }
                try {
                    URI nextUri = currentUrl.toURI().resolve(location.trim());
                    currentUrl = nextUri.toURL();
                } catch (java.net.URISyntaxException ex) {
                    throw new IOException("Invalid redirect URL: " + location, ex);
                }
                continue;
            }
            return conn;
        }
        throw new IOException("Exceeded maximum HTTP redirects (" + MAX_REDIRECTS + ")");
    }

    private static SSLSocketFactory pinnedSocketFactory(SSLSocketFactory delegate, InetAddress pinnedIp) {
        return new SSLSocketFactory() {
            @Override
            public String[] getDefaultCipherSuites() { return delegate.getDefaultCipherSuites(); }
            @Override
            public String[] getSupportedCipherSuites() { return delegate.getSupportedCipherSuites(); }

            @Override
            public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
                return delegate.createSocket(s, host, port, autoClose);
            }

            @Override
            public Socket createSocket(String host, int port) throws IOException {
                Socket raw = new Socket();
                raw.connect(new InetSocketAddress(pinnedIp, port), 15_000);
                return delegate.createSocket(raw, host, port, true);
            }

            @Override
            public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
                Socket raw = new Socket();
                raw.bind(new InetSocketAddress(localHost, localPort));
                raw.connect(new InetSocketAddress(pinnedIp, port), 15_000);
                return delegate.createSocket(raw, host, port, true);
            }

            @Override
            public Socket createSocket(InetAddress host, int port) throws IOException {
                if (GitUrlValidator.isBlockedAddress(host)) {
                    throw new IOException("Blocked private address: " + host.getHostAddress());
                }
                return delegate.createSocket(pinnedIp, port);
            }

            @Override
            public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
                if (GitUrlValidator.isBlockedAddress(address)) {
                    throw new IOException("Blocked private address: " + address.getHostAddress());
                }
                return delegate.createSocket(pinnedIp, port, localAddress, localPort);
            }
        };
    }

    private final class SsrfSafeHttpConnection implements HttpConnection {
        private URL currentUrl;
        private HttpURLConnection delegate;
        private int connectTimeout;
        private int readTimeout;
        private final java.util.Map<String, String> pendingHeaders = new java.util.LinkedHashMap<>();
        private String method = "GET";
        private boolean doOutput;
        private boolean useCaches;
        private Integer fixedStreamingLength;
        private Integer chunkedLength;

        private SsrfSafeHttpConnection(URL url) throws IOException {
            this.currentUrl = url;
            openNewDelegate(url);
        }

        private void openNewDelegate(URL url) throws IOException {
            InetAddress pinnedIp = validateTargetAndResolvePinnedIp(url);
            URL effectiveUrl = (connectOverrideHost != null && connectOverridePort > 0)
                    ? new URL(url.getProtocol(), connectOverrideHost, connectOverridePort, url.getFile())
                    : url;
            HttpURLConnection conn = (HttpURLConnection) effectiveUrl.openConnection(Proxy.NO_PROXY);
            conn.setInstanceFollowRedirects(false);
            if (conn instanceof HttpsURLConnection httpsConn) {
                httpsConn.setSSLSocketFactory(pinnedSocketFactory(httpsConn.getSSLSocketFactory(), pinnedIp));
            }
            if (connectTimeout > 0) conn.setConnectTimeout(connectTimeout);
            if (readTimeout > 0) conn.setReadTimeout(readTimeout);
            conn.setRequestMethod(method);
            conn.setDoOutput(doOutput);
            conn.setUseCaches(useCaches);
            if (fixedStreamingLength != null) conn.setFixedLengthStreamingMode(fixedStreamingLength);
            if (chunkedLength != null) conn.setChunkedStreamingMode(chunkedLength);
            for (var entry : pendingHeaders.entrySet()) {
                conn.setRequestProperty(entry.getKey(), entry.getValue());
            }
            this.delegate = conn;
        }

        @Override
        public int getResponseCode() throws IOException {
            for (int hop = 0; hop < MAX_REDIRECTS; hop++) {
                int code = delegate.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = delegate.getHeaderField("Location");
                    delegate.disconnect();
                    if (location == null || location.isBlank()) {
                        throw new IOException("Redirect response missing Location header");
                    }
                    try {
                        URI next = currentUrl.toURI().resolve(location.trim());
                        currentUrl = next.toURL();
                    } catch (Exception ex) {
                        throw new IOException("Invalid redirect target: " + location, ex);
                    }
                    if ("POST".equalsIgnoreCase(method) && (code == 301 || code == 302 || code == 303)) {
                        method = "GET";
                        doOutput = false;
                    }
                    openNewDelegate(currentUrl);
                    continue;
                }
                return code;
            }
            throw new IOException("Exceeded maximum redirects during Git HTTP fetch");
        }

        @Override public URL getURL() { return currentUrl; }
        @Override public String getResponseMessage() throws IOException { return delegate.getResponseMessage(); }
        @Override public Map<String, List<String>> getHeaderFields() { return delegate.getHeaderFields(); }
        @Override public void setRequestProperty(String key, String value) {
            pendingHeaders.put(key, value);
            delegate.setRequestProperty(key, value);
        }
        @Override public void setRequestMethod(String method) throws ProtocolException {
            this.method = method;
            delegate.setRequestMethod(method);
        }
        @Override public void setUseCaches(boolean usecaches) {
            this.useCaches = usecaches;
            delegate.setUseCaches(usecaches);
        }
        @Override public void setConnectTimeout(int timeout) {
            this.connectTimeout = timeout;
            delegate.setConnectTimeout(timeout);
        }
        @Override public void setReadTimeout(int timeout) {
            this.readTimeout = timeout;
            delegate.setReadTimeout(timeout);
        }
        @Override public String getContentType() { return delegate.getContentType(); }
        @Override public InputStream getInputStream() throws IOException { return delegate.getInputStream(); }
        @Override public String getHeaderField(String name) { return delegate.getHeaderField(name); }
        @Override public List<String> getHeaderFields(String name) { return delegate.getHeaderFields().get(name); }
        @Override public int getContentLength() { return delegate.getContentLength(); }
        @Override public void setInstanceFollowRedirects(boolean followRedirects) {
            // Explicitly ignore attempts to re-enable unchecked automatic redirects
            delegate.setInstanceFollowRedirects(false);
        }
        @Override public void setDoOutput(boolean dooutput) {
            this.doOutput = dooutput;
            delegate.setDoOutput(dooutput);
        }
        @Override public void setFixedLengthStreamingMode(int contentLength) {
            this.fixedStreamingLength = contentLength;
            delegate.setFixedLengthStreamingMode(contentLength);
        }
        @Override public OutputStream getOutputStream() throws IOException { return delegate.getOutputStream(); }
        @Override public void setChunkedStreamingMode(int chunklen) {
            this.chunkedLength = chunklen;
            delegate.setChunkedStreamingMode(chunklen);
        }
        @Override public String getRequestMethod() { return method; }
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() throws IOException { delegate.connect(); }
        @Override public void configure(KeyManager[] km, TrustManager[] tm, SecureRandom random) throws java.security.NoSuchAlgorithmException, java.security.KeyManagementException {
            if (delegate instanceof HttpsURLConnection httpsConn) {
                SSLContext ctx = SSLContext.getInstance("TLS");
                ctx.init(km, tm, random);
                InetAddress pinnedIp;
                try {
                    pinnedIp = validateTargetAndResolvePinnedIp(currentUrl);
                } catch (IOException ex) {
                    throw new IllegalStateException(ex);
                }
                httpsConn.setSSLSocketFactory(pinnedSocketFactory(ctx.getSocketFactory(), pinnedIp));
            }
        }
        @Override public void setHostnameVerifier(HostnameVerifier hostnameverifier) {
            if (delegate instanceof HttpsURLConnection httpsConn) {
                httpsConn.setHostnameVerifier(hostnameverifier);
            }
        }
    }
}
