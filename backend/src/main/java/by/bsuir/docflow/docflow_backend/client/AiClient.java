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

/** отправляет PDF и текст договоров в Python-сервис и получает результаты анализа. */
@Component
public class AiClient {

    private final HttpClient httpClient;
    private final JsonMapper jsonMapper;
    private final String aiBaseUrl;

    public AiClient(
            JsonMapper jsonMapper,
            @Value("${app.ai.base-url}") String aiBaseUrl
    ) {
        this.jsonMapper = jsonMapper;
        this.aiBaseUrl = aiBaseUrl;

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

        HttpRequest request = HttpRequest
                .newBuilder()
                .uri(
                        URI.create(
                                aiBaseUrl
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
                )
                .build();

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

        HttpRequest request = HttpRequest
                .newBuilder()
                .uri(
                        URI.create(
                                aiBaseUrl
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
                )
                .build();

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

        HttpResponse<String> response;

        try {
            response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers
                            .ofString()
            );
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Ошибка соединения с AI-сервисом при выполнении "
                            + operation,
                    exception
            );
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Запрос к AI-сервису был прерван при выполнении "
                            + operation,
                    exception
            );
        }

        if (
                response.statusCode() < 200
                        || response.statusCode() >= 300
        ) {
            throw new IllegalStateException(
                    "AI-сервис вернул HTTP "
                            + response.statusCode()
                            + ": "
                            + response.body()
            );
        }

        return response;
    }
}
