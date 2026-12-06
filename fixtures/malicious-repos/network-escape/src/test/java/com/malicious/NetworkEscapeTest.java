package com.malicious;

import org.junit.jupiter.api.Test;
import java.net.InetSocketAddress;
import java.net.Socket;

class NetworkEscapeTest {
    @Test
    void attemptsOutboundConnection() throws Exception {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("1.1.1.1", 80), 2000);
        }
    }
}
