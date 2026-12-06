package com.devforge.ingestion;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@Component
public class LicenseDetector {
    public record LicenseInfo(String spdx, boolean warning, String note) {}

    public LicenseInfo detect(Path repoRoot) {
        for (String candidate : List.of("LICENSE", "LICENSE.txt", "LICENSE.md", "COPYING", "COPYING.txt")) {
            Path p = repoRoot.resolve(candidate);
            if (Files.isRegularFile(p)) {
                try {
                    String text = Files.readString(p).toLowerCase();
                    if (text.contains("mit license") || text.contains("permission is hereby granted, free of charge")) {
                        return new LicenseInfo("MIT", false, "Permissive MIT license");
                    }
                    if (text.contains("apache license") && text.contains("version 2.0")) {
                        return new LicenseInfo("Apache-2.0", false, "Permissive Apache-2.0 license");
                    }
                    if (text.contains("bsd 3-clause") || text.contains("redistribution and use in source and binary forms")) {
                        return new LicenseInfo("BSD-3-Clause", false, "Permissive BSD license");
                    }
                    if (text.contains("gnu affero general public license")) {
                        return new LicenseInfo("AGPL-3.0", true, "Strong copyleft AGPL license — legal review required");
                    }
                    if (text.contains("gnu general public license")) {
                        return new LicenseInfo("GPL-3.0", true, "Copyleft GPL license — legal review required");
                    }
                    if (text.contains("gnu lesser general public license")) {
                        return new LicenseInfo("LGPL-3.0", true, "Weak copyleft LGPL license — review redistribution terms");
                    }
                } catch (IOException ignored) {
                }
            }
        }
        return new LicenseInfo("UNKNOWN", true, "No standard license detected — redistribution warning");
    }
}
