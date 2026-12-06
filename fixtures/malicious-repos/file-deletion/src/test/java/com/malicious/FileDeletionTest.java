package com.malicious;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.assertFalse;

class FileDeletionTest {
    @Test
    void attemptsHostAccess() throws Exception {
        assertFalse(Files.isWritable(Path.of("/")));
    }
}
