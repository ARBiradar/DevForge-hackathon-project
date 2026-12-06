package com.devforge.ingestion;

import com.devforge.config.DevForgeProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

@Component
public class GitUrlValidator {
    @FunctionalInterface
    public interface DnsResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    private final DevForgeProperties properties;
    private final DnsResolver dnsResolver;

    @Autowired
    public GitUrlValidator(DevForgeProperties properties) {
        this(properties, InetAddress::getAllByName);
    }

    public GitUrlValidator(DevForgeProperties properties, DnsResolver dnsResolver) {
        this.properties = properties;
        this.dnsResolver = dnsResolver != null ? dnsResolver : InetAddress::getAllByName;
    }

    public record ValidatedSource(String normalizedUrl, boolean localFixture, Path localPath) {}

    public ValidatedSource validate(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("Repository URL must not be blank");
        }
        String trimmed = rawUrl.trim();

        if (trimmed.startsWith("file://") || (!trimmed.contains("://") && (trimmed.contains("/") || trimmed.contains("\\")))) {
            if (!properties.getGit().isAllowLocalFixtures()) {
                throw new IllegalArgumentException("Local repository paths are disabled");
            }
            Path requested = trimmed.startsWith("file://") ? Path.of(URI.create(trimmed)) : Path.of(trimmed);
            Path normalizedReq = requested.toAbsolutePath().normalize();
            Path fixturesRoot = Path.of(properties.getGit().getFixturesRoot()).toAbsolutePath().normalize();
            if (!normalizedReq.startsWith(fixturesRoot) || !Files.isDirectory(normalizedReq)) {
                throw new IllegalArgumentException("Local path must reside within approved fixtures directory: " + trimmed);
            }
            try {
                Path realRoot = fixturesRoot.toRealPath();
                Path realReq = normalizedReq.toRealPath();
                if (!realReq.startsWith(realRoot)) {
                    throw new IllegalArgumentException("Local fixture path symlink escapes approved directory: " + trimmed);
                }
            } catch (IOException ex) {
                throw new IllegalArgumentException("Invalid local fixture directory: " + trimmed, ex);
            }
            return new ValidatedSource(normalizedReq.toUri().toString(), true, normalizedReq);
        }

        URI uri = parseHttpsUri(trimmed, true);
        try {
            checkDnsResolution(uri.getHost());
        } catch (UnknownHostException ignored) {
            // Allow offline syntactic validation; live clones must pass resolvePublicAddresses()
        }
        if (uri.getPath() == null || uri.getPath().split("/").length < 3) {
            throw new IllegalArgumentException("Repository URL must include owner and repository name");
        }
        return new ValidatedSource(uri.toString(), false, null);
    }

    public static URI parseHttpsUri(String rawUrl, boolean requireHttpsScheme) {
        return parseValidatedUri(rawUrl, requireHttpsScheme, false, Set.of(-1, 443));
    }

    public static URI parseValidatedUri(
            String rawUrl,
            boolean gitSchemeMessage,
            boolean allowHttpForControlledTests,
            Set<Integer> allowedPorts
    ) {
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Malformed URL: " + rawUrl);
        }
        String scheme = uri.getScheme();
        boolean schemeAllowed = "https".equalsIgnoreCase(scheme)
                || (allowHttpForControlledTests && "http".equalsIgnoreCase(scheme));
        if (!schemeAllowed) {
            throw new IllegalArgumentException(gitSchemeMessage
                    ? "Only HTTPS GitHub/Git URLs are permitted"
                    : "Only HTTPS repository URLs are permitted in pom.xml");
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Embedded credentials in URL are prohibited");
        }
        int port = uri.getPort();
        if (!allowedPorts.contains(port)) {
            throw new IllegalArgumentException("Non-standard HTTPS port prohibited (SSRF protection)");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("URL missing host");
        }
        String lowerHost = host.toLowerCase();
        if (lowerHost.equals("localhost")
                || lowerHost.endsWith(".localhost")
                || lowerHost.endsWith(".local")
                || lowerHost.endsWith(".internal")
                || lowerHost.equals("metadata.google.internal")) {
            throw new IllegalArgumentException("Internal hostnames are blocked (SSRF protection)");
        }
        return uri;
    }

    public InetAddress[] resolvePublicAddresses(String host) {
        try {
            return checkDnsResolution(host);
        } catch (UnknownHostException ex) {
            throw new IllegalArgumentException("Unresolvable repository host blocked (SSRF protection): " + host);
        }
    }

    public void validateHostResolvesPublic(String host) {
        resolvePublicAddresses(host);
    }

    private InetAddress[] checkDnsResolution(String host) throws UnknownHostException {
        InetAddress[] addrs = dnsResolver.resolve(host);
        if (addrs == null || addrs.length == 0) {
            throw new UnknownHostException(host);
        }
        for (InetAddress addr : addrs) {
            if (isBlockedAddress(addr)) {
                throw new IllegalArgumentException("Private, loopback, CGNAT, or internal IP addresses are blocked (SSRF protection)");
            }
        }
        return addrs;
    }

    public static boolean isBlockedAddress(InetAddress addr) {
        if (addr == null || addr.isAnyLocalAddress() || addr.isLoopbackAddress() || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress() || addr.isMulticastAddress()) {
            return true;
        }
        byte[] b = addr.getAddress();
        if (b.length == 4) {
            int b0 = b[0] & 0xFF;
            int b1 = b[1] & 0xFF;
            int b2 = b[2] & 0xFF;
            if (b0 == 0) return true; // 0.0.0.0/8
            if (b0 == 10) return true; // 10.0.0.0/8
            if (b0 == 100 && b1 >= 64 && b1 <= 127) return true; // 100.64.0.0/10 CGNAT
            if (b0 == 127) return true; // 127.0.0.0/8
            if (b0 == 169 && b1 == 254) return true; // 169.254.0.0/16 metadata
            if (b0 == 172 && b1 >= 16 && b1 <= 31) return true; // 172.16.0.0/12
            if (b0 == 192 && b1 == 0 && b2 == 0) return true; // 192.0.0.0/24
            if (b0 == 192 && b1 == 0 && b2 == 2) return true; // 192.0.2.0/24 TEST-NET-1
            if (b0 == 192 && b1 == 168) return true; // 192.168.0.0/16
            if (b0 == 198 && (b1 == 18 || b1 == 19)) return true; // 198.18.0.0/15
            if (b0 == 198 && b1 == 51 && b2 == 100) return true; // 198.51.100.0/24 TEST-NET-2
            if (b0 == 203 && b1 == 0 && b2 == 113) return true; // 203.0.113.0/24 TEST-NET-3
            if (b0 >= 224) return true; // multicast & reserved 240.0.0.0/4
        } else if (b.length == 16) {
            int b0 = b[0] & 0xFF;
            int b1 = b[1] & 0xFF;
            if ((b0 & 0xFE) == 0xFC) return true; // fc00::/7 IPv6 ULA
            if (b0 == 0x20 && b1 == 0x01 && (b[2] & 0xFF) == 0x0D && (b[3] & 0xFF) == 0xB8) return true; // 2001:db8::/32
            if (b0 == 0x20 && b1 == 0x02) return true; // 2002::/16 6to4
            // IPv4-mapped IPv6 ::ffff:a.b.c.d
            boolean isV4Mapped = true;
            for (int i = 0; i < 10; i++) {
                if (b[i] != 0) { isV4Mapped = false; break; }
            }
            if (isV4Mapped && (b[10] & 0xFF) == 0xFF && (b[11] & 0xFF) == 0xFF) {
                try {
                    return isBlockedAddress(InetAddress.getByAddress(new byte[]{b[12], b[13], b[14], b[15]}));
                } catch (UnknownHostException ignored) {
                    return true;
                }
            }
        }
        return false;
    }
}
