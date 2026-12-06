package com.devforge.ai;

/**
 * Provider-neutral LLM Gateway interface (NFR-011, INT-002).
 */
public interface LlmGateway {
    LlmResponse generate(LlmRequest request);
}
