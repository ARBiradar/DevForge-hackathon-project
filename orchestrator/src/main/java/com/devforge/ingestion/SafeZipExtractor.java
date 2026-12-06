package com.devforge.ingestion;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Component
public class SafeZipExtractor {
    private static final int MAX_ENTRIES = 10_000;
    private static final long MAX_UNCOMPRESSED_BYTES = 209_715_200L; // 200 MB

    public long extract(InputStream inputStream, Path targetRoot, long maxCompressedBytes, long reportedSize) throws IOException {
        if (reportedSize > maxCompressedBytes) {
            throw new IllegalArgumentException("ZIP upload exceeds maximum allowed size of " + (maxCompressedBytes / (1024 * 1024)) + " MB");
        }
        Files.createDirectories(targetRoot);
        Path normalizedRoot = targetRoot.toAbsolutePath().normalize();

        int entries = 0;
        long totalBytes = 0;
        byte[] buffer = new byte[8192];

        try (ZipInputStream zis = new ZipInputStream(inputStream)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries++;
                if (entries > MAX_ENTRIES) {
                    throw new IllegalArgumentException("ZIP archive exceeds maximum entry count (" + MAX_ENTRIES + ")");
                }
                String name = entry.getName();
                if (name.contains("\0") || name.contains(":") || name.startsWith("/") || name.startsWith("\\")) {
                    throw new IllegalArgumentException("Unsafe ZIP entry path rejected: " + name);
                }
                Path resolved = normalizedRoot.resolve(name).normalize();
                if (!resolved.startsWith(normalizedRoot)) {
                    throw new IllegalArgumentException("Zip-slip path traversal detected: " + name);
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(resolved);
                } else {
                    Files.createDirectories(resolved.getParent());
                    try (var out = Files.newOutputStream(resolved)) {
                        int read;
                        while ((read = zis.read(buffer)) != -1) {
                            totalBytes += read;
                            if (totalBytes > MAX_UNCOMPRESSED_BYTES) {
                                throw new IllegalArgumentException("Uncompressed archive exceeds 200 MB limit (zip-bomb protection)");
                            }
                            out.write(buffer, 0, read);
                        }
                    }
                }
                zis.closeEntry();
            }
        }
        return totalBytes;
    }
}
