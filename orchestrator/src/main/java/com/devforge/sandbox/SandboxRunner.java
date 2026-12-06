package com.devforge.sandbox;

public interface SandboxRunner {
    SandboxResult execute(SandboxCommand command);
    String mode();
    String imageDigest();
}
