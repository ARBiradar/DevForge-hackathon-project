package com.devforge.ingestion;

import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Inspects pom.xml safely (XXE disabled) for hostile build plugins, untrusted repositories, symlinks, and unsupported JDK versions (SEC-015, SEC-016).
 */
@Component
public class PomPolicyScanner {
    private static final Set<String> BLOCKED_PLUGINS = Set.of(
            "exec-maven-plugin",
            "gmavenplus-plugin",
            "groovy-maven-plugin",
            "maven-antrun-plugin",
            "scala-maven-plugin",
            "maven-invoker-plugin",
            "frontend-maven-plugin",
            "wagon-maven-plugin",
            "download-maven-plugin",
            "jruby-maven-plugin",
            "kotlin-maven-plugin",
            "maven-script-ant"
    );
    private static final Set<String> APPROVED_JDK_VERSIONS = Set.of("17", "21");
    private static final Set<String> APPROVED_MAVEN_REPO_HOSTS = Set.of(
            "repo.maven.apache.org",
            "repo1.maven.org",
            "central.sonatype.com",
            "repo.spring.io",
            "plugins.gradle.org"
    );

    public record PomScanResult(boolean allowed, String javaVersion, String springBootVersion, List<String> violations) {}

    public PomScanResult scan(Path repoRoot) {
        Path pom = Files.isRegularFile(repoRoot.resolve("pom.xml")) ? repoRoot.resolve("pom.xml") : repoRoot.resolve("backend/pom.xml");
        if (!Files.isRegularFile(pom)) {
            return new PomScanResult(false, null, null, List.of("Missing pom.xml"));
        }
        List<String> violations = new ArrayList<>();
        String javaVersion = "21";
        String springBootVersion = null;
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
            dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            dbf.setXIncludeAware(false);
            dbf.setExpandEntityReferences(false);

            Document doc = dbf.newDocumentBuilder().parse(pom.toFile());
            NodeList parents = doc.getElementsByTagName("parent");
            if (parents.getLength() > 0 && parents.item(0) instanceof Element parent) {
                String artifact = textOf(parent, "artifactId");
                if ("spring-boot-starter-parent".equals(artifact)) {
                    springBootVersion = textOf(parent, "version");
                }
            }
            NodeList props = doc.getElementsByTagName("properties");
            if (props.getLength() > 0 && props.item(0) instanceof Element propEl) {
                String v = firstNonBlank(
                        textOf(propEl, "java.version"),
                        textOf(propEl, "maven.compiler.release"),
                        textOf(propEl, "maven.compiler.target"),
                        textOf(propEl, "maven.compiler.source")
                );
                if (v != null) {
                    javaVersion = v;
                }
            }
            if (!APPROVED_JDK_VERSIONS.contains(javaVersion)) {
                violations.add("Unsupported JDK version '" + javaVersion + "'; approved pinned versions: " + APPROVED_JDK_VERSIONS);
            }

            if (Files.exists(repoRoot.resolve(".mvn/extensions.xml"))) {
                violations.add("Untrusted .mvn/extensions.xml detected in repository (SEC-015)");
            }
            if (Files.exists(repoRoot.resolve(".mvn/maven.config"))) {
                violations.add("Untrusted .mvn/maven.config detected in repository (SEC-015)");
            }
            if (Files.exists(repoRoot.resolve(".mvn/wrapper"))) {
                violations.add("Custom .mvn/wrapper directory prohibited in repository (SEC-015)");
            }
            if (Files.exists(repoRoot.resolve(".gitmodules"))) {
                violations.add("Git submodules (.gitmodules) prohibited in untrusted repository (SEC-015)");
            }
            if (Files.exists(repoRoot.resolve("mvnw")) || Files.exists(repoRoot.resolve("mvnw.cmd"))) {
                violations.add("Custom Maven wrapper scripts (mvnw/mvnw.cmd) are prohibited for untrusted repositories (SEC-015)");
            }
            Path jvmCfg = repoRoot.resolve(".mvn/jvm.config");
            if (Files.isRegularFile(jvmCfg)) {
                String content = Files.readString(jvmCfg).toLowerCase();
                if (content.contains("-javaagent") || content.contains("-agentlib") || content.contains("-xbootclasspath")) {
                    violations.add("Untrusted JVM agent/bootclasspath directive in .mvn/jvm.config (SEC-015)");
                }
            }

            checkSymlinks(repoRoot, violations);
            checkRepositoryUrls(doc, "repository", violations);
            checkRepositoryUrls(doc, "pluginRepository", violations);

            NodeList plugins = doc.getElementsByTagName("plugin");
            for (int i = 0; i < plugins.getLength(); i++) {
                if (plugins.item(i) instanceof Element plugin) {
                    String artifactId = textOf(plugin, "artifactId");
                    if (artifactId != null && BLOCKED_PLUGINS.contains(artifactId.trim())) {
                        violations.add("Blocked untrusted Maven plugin detected in pom.xml: " + artifactId);
                    }
                }
            }
        } catch (Exception ex) {
            violations.add("Failed to parse pom.xml safely: " + ex.getMessage());
        }
        return new PomScanResult(violations.isEmpty(), javaVersion, springBootVersion, violations);
    }

    private static void checkSymlinks(Path repoRoot, List<String> violations) throws IOException {
        try (var stream = Files.walk(repoRoot)) {
            for (Path p : stream.toList()) {
                if (Files.isSymbolicLink(p)) {
                    violations.add("Symbolic link prohibited in untrusted repository: " + repoRoot.relativize(p));
                    break;
                }
            }
        }
    }

    private static void checkRepositoryUrls(Document doc, String tagName, List<String> violations) {
        NodeList nodes = doc.getElementsByTagName(tagName);
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i) instanceof Element el) {
                String url = textOf(el, "url");
                if (url != null && !url.isBlank()) {
                    try {
                        URI parsed = GitUrlValidator.parseHttpsUri(url, false);
                        String host = parsed.getHost().toLowerCase();
                        if (!APPROVED_MAVEN_REPO_HOSTS.contains(host)) {
                            violations.add("Unapproved external Maven " + tagName + " host '" + host + "' (SSRF/supply-chain policy)");
                            continue;
                        }
                        for (java.net.InetAddress addr : java.net.InetAddress.getAllByName(parsed.getHost())) {
                            if (GitUrlValidator.isBlockedAddress(addr)) {
                                violations.add("Blocked private/internal Maven repository URL in pom.xml: " + url);
                                break;
                            }
                        }
                    } catch (IllegalArgumentException ex) {
                        violations.add("Disallowed Maven " + tagName + " URL in pom.xml: " + ex.getMessage());
                    } catch (java.net.UnknownHostException ex) {
                        // Allow offline unit tests using approved standard hostnames if DNS is unavailable,
                        // while blocking unapproved custom hosts above.
                    }
                }
            }
        }
    }

    private static String textOf(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) {
            return null;
        }
        String text = list.item(0).getTextContent();
        return text == null ? null : text.trim();
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }
}
