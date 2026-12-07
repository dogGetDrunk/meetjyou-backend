package com.dogGetDrunk.meetjyou.loadtest.realistic;

import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SetupClientTest {

    /**
     * Production nginx serves HTTP/2 and closes a connection with GOAWAY after its request limit
     * (1,000 by default); the JDK client then fails the in-flight request instead of resending it,
     * so a 1,872-account fixture died midway. On HTTP/1.1 nginx announces the close in the
     * response and the next request simply opens a new connection.
     */
    @Test
    void setupCallsUseHttp11SoAConnectionLimitNeverFailsARequest() {
        SetupClient client = new SetupClient("https://example.invalid");

        assertEquals(HttpClient.Version.HTTP_1_1, client.httpVersion());
    }
}
