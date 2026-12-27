package by.bsuir.docflow.docflow_backend.client;

import by.bsuir.docflow.docflow_backend.intelligence.dto.AiAnalyzeResponse;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiRiskAnalysisResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** отправляет PDF и текст договоров в Python-сервис и получает результаты анализа. */
@Component
public class AiClient {

    private final HttpClient httpClient;
    private final JsonMapper jsonMapper;
    private final List<String> aiBaseUrls;
    private final String internalToken;
    private final AtomicInteger nextEndpoint = new AtomicInteger();

    public AiClient(
            JsonMapper jsonMapper,
            @Value("${app.ai.base-urls:${app.ai.base-url}}") String aiBaseUrls,
            @Value("${app.ai.internal-token:}") String internalToken
    ) {
        this.jsonMapper = jsonMapper;
        this.internalToken = internalToken;
        this.aiBaseUrls = java.util.Arrays.stream(aiBaseUrls.split(","))
                .map(String::trim).filter(url -> !url.isBlank())
                .map(url -> url.replaceAll("/+$", "")).toList();
        if (this.aiBaseUrls.isEmpty()) throw new IllegalArgumentException("Не задан адрес AI-сервиса");

        this.httpClient = HttpClient
                .newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(
                        Duration.ofSeconds(10)
                )
                .build();
    }

    /** передаёт PDF в Python-сервис и получает текст с результатом классификации. */
    public AiAnalyzeResponse analyze(Path filePath) {

        if (filePath == null) {
            throw new IllegalArgumentException(
                    "Путь к файлу отсутствует"
            );
        }

        Path normalizedPath = filePath
                .toAbsolutePath()
                .normalize();

        if (!Files.exists(normalizedPath)) {
            throw new IllegalStateException(
                    "Файл для AI-анализа не найден: "
                            + normalizedPath
            );
        }

        if (!Files.isRegularFile(normalizedPath)) {
            throw new IllegalStateException(
                    "Путь не является файлом: "
                            + normalizedPath
            );
        }

        byte[] fileBytes;

        try {
            fileBytes = Files.readAllBytes(
                    normalizedPath
            );
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Не удалось прочитать файл для AI-анализа: "
                            + normalizedPath,
                    exception
            );
        }

        if (fileBytes.length == 0) {
            throw new IllegalStateException(
                    "Файл для AI-анализа пуст"
            );
        }

        String filename = normalizedPath
                .getFileName()
                .toString();

        HttpRequest.Builder requestBuilder = HttpRequest
                .newBuilder()
                .uri(
                        URI.create(
                                nextBaseUrl()
                                        + "/internal/analyze"
                        )
                )
                .version(HttpClient.Version.HTTP_1_1)
                .timeout(
                        Duration.ofSeconds(60)
                )
                .header(
                        "Content-Type",
                        "application/pdf"
                )
                .header(
                        "Accept",
                        "application/json"
                )
                .header(
                        "X-Filename",
                        filename
                )
                .POST(
                        HttpRequest.BodyPublishers
                                .ofByteArray(
                                        fileBytes
                                )
                );
        if (!internalToken.isBlank()) requestBuilder.header("X-DocFlow-Token", internalToken);
        HttpRequest request = requestBuilder.build();

        HttpResponse<String> response =
                send(
                        request,
                        "AI-анализа документа"
                );

        try {
            return jsonMapper.readValue(
                    response.body(),
                    AiAnalyzeResponse.class
            );
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Не удалось разобрать ответ AI-сервиса",
                    exception
            );
        }
    }

    /** передаёт текст договора в Python-сервис для оценки рисков. */
    public AiRiskAnalysisResponse analyzeRisks(
            String text
    ) {
        return analyzeRisks(text, null);
    }

    /** передаёт текст с разбиением по страницам для привязки рисков к PDF. */
    public AiRiskAnalysisResponse analyzeRisks(
            String text,
            List<String> pageTexts
    ) {

        if (
                text == null
                        || text.isBlank()
        ) {
            throw new IllegalArgumentException(
                    "Текст договора для анализа рисков отсутствует"
            );
        }

        String requestBody;

        try {
            requestBody =
                    jsonMapper.writeValueAsString(
                            pageTexts == null
                                    ? Map.of("text", text)
                                    : Map.of("text", text, "pageTexts", pageTexts)
                    );
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Не удалось сформировать запрос анализа рисков",
                    exception
            );
        }

        HttpRequest.Builder requestBuilder = HttpRequest
                .newBuilder()
                .uri(
                        URI.create(
                                nextBaseUrl()
                                        + "/analyze-risks-text"
                        )
                )
                .version(HttpClient.Version.HTTP_1_1)
                .timeout(
                        Duration.ofSeconds(60)
                )
                .header(
                        "Content-Type",
                        "application/json; charset=UTF-8"
                )
                .header(
                        "Accept",
                        "application/json"
                )
                .POST(
                        HttpRequest.BodyPublishers
                                .ofString(
                                        requestBody
                                )
                );
        if (!internalToken.isBlank()) requestBuilder.header("X-DocFlow-Token", internalToken);
        HttpRequest request = requestBuilder.build();

        HttpResponse<String> response =
                send(
                        request,
                        "AI-анализа рисков"
                );

        try {
            return jsonMapper.readValue(
                    response.body(),
                    AiRiskAnalysisResponse.class
            );
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Не удалось разобрать результат анализа рисков",
                    exception
            );
        }
    }

    private HttpResponse<String> send(
            HttpRequest request,
            String operation
    ) {
        HttpRequest current = request;
        for (int attempt = 0; attempt < aiBaseUrls.size(); attempt++) {
            HttpResponse<String> response;
            try {
                response = httpClient.send(current, HttpResponse.BodyHandlers.ofString());
            } catch (IOException exception) {
                if (attempt + 1 < aiBaseUrls.size()) {
                    current = onNextEndpoint(current);
                    continue;
                }
                throw new IllegalStateException("Ошибка соединения с AI-сервисом при выполнении "
                        + operation, exception);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Запрос к AI-сервису был прерван при выполнении "
                        + operation, exception);
            }
            if (response.statusCode() >= 200 && response.statusCode() < 300) return response;
            if (attempt + 1 < aiBaseUrls.size() &&
                    (response.statusCode() == 502 || response.statusCode() == 503 || response.statusCode() == 504)) {
                current = onNextEndpoint(current);
                continue;
            }
            throw new IllegalStateException("AI-сервис вернул HTTP "
                    + response.statusCode() + ": " + response.body());
        }
        throw new IllegalStateException("Не удалось выбрать AI-сервис");
    }

    private HttpRequest onNextEndpoint(HttpRequest current) {
        String path = current.uri().getRawPath();
        if (current.uri().getRawQuery() != null) path += "?" + current.uri().getRawQuery();
        return HttpRequest.newBuilder(current, (name, value) -> true)
                .uri(URI.create(nextBaseUrl() + path)).build();
    }

    String nextBaseUrl() {
        return aiBaseUrls.get(Math.floorMod(nextEndpoint.getAndIncrement(), aiBaseUrls.size()));
    }
}
