package com.malicious;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class GreeterTest {
    @Test
    void greetsUser() {
        assertEquals("Hello, Ada", new Greeter().greet("Ada"));
    }
}
