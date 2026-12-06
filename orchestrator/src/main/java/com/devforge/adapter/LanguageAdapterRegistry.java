package com.devforge.adapter;

import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.List;

@Component
public class LanguageAdapterRegistry {
    private final List<LanguageAdapter> adapters;

    public LanguageAdapterRegistry(List<LanguageAdapter> adapters) {
        this.adapters = adapters;
    }

    public LanguageAdapter resolveForRepo(Path repoRoot) {
        return adapters.stream()
                .filter(a -> a.supports(repoRoot))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No supported language/build tool detected (supported: Java/Maven, Python/pytest)"));
    }

    public LanguageAdapter resolveByLanguage(String language) {
        return adapters.stream()
                .filter(a -> a.language().equalsIgnoreCase(language))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unsupported language: " + language));
    }
}
