package com.devforge.ai;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component
public class PromptLoader {
    public record PromptTemplate(String version, String body) {}

    public PromptTemplate load(String name) {
        try {
            ClassPathResource resource = new ClassPathResource("prompts/" + name);
            String text = resource.getContentAsString(StandardCharsets.UTF_8);
            String version = name;
            for (String line : text.split("\\R")) {
                if (line.startsWith("# PROMPT_VERSION:")) {
                    version = line.substring("# PROMPT_VERSION:".length()).trim();
                    break;
                }
            }
            return new PromptTemplate(version, text);
        } catch (IOException ex) {
            throw new IllegalStateException("Missing versioned prompt template: " + name, ex);
        }
    }
}
