package by.bsuir.docflow.docflow_backend.client;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AiClientEndpointSelectionTest {
    @Test
    void distributesConsecutiveRequestsBetweenConfiguredAiNodes() {
        AiClient client = new AiClient(JsonMapper.builder().build(),
                "http://ai:8000/, http://ai-replica:8000/", "secret");

        assertEquals("http://ai:8000", client.nextBaseUrl());
        assertEquals("http://ai-replica:8000", client.nextBaseUrl());
        assertEquals("http://ai:8000", client.nextBaseUrl());
    }

    @Test
    void retriesStatelessRiskAnalysisOnSecondNodeAfterTemporaryFailure() throws Exception {
        HttpServer unavailable = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        HttpServer available = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger firstCalls = new AtomicInteger();
        AtomicInteger secondCalls = new AtomicInteger();
        unavailable.createContext("/analyze-risks-text", exchange -> {
            firstCalls.incrementAndGet();
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });
        available.createContext("/analyze-risks-text", exchange -> {
            secondCalls.incrementAndGet();
            byte[] result = "{\"riskLevel\":\"LOW\",\"riskScore\":0,\"riskCount\":0,\"risks\":[]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, result.length);
            try (var output = exchange.getResponseBody()) { output.write(result); }
        });
        unavailable.start();
        available.start();
        try {
            AiClient client = new AiClient(JsonMapper.builder().build(),
                    "http://127.0.0.1:" + unavailable.getAddress().getPort() + ","
                            + "http://127.0.0.1:" + available.getAddress().getPort(), "secret");

            assertEquals(0, client.analyzeRisks("Тестовое условие договора").getRiskScore());
            assertEquals(1, firstCalls.get());
            assertEquals(1, secondCalls.get());
        } finally {
            unavailable.stop(0);
            available.stop(0);
        }
    }
}
