package by.bsuir.docflow.docflow_backend.documents.batch;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.intelligence.model.AiProcessingResult;
import by.bsuir.docflow.docflow_backend.intelligence.model.enums.AiProcessingStatus;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import by.bsuir.docflow.docflow_backend.intelligence.service.AiProcessingService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** обрабатывает сохранённую очередь независимо от открытой вкладки пользователя. */
@Component
public class DocumentBatchWorker {
    private static final Logger log = LoggerFactory.getLogger(DocumentBatchWorker.class);
    private final DocumentBatchService batches;
    private final AiProcessingService analysis;
    private final DocumentRepository documents;
    private final AiProcessingResultRepository results;

    public DocumentBatchWorker(DocumentBatchService batches, AiProcessingService analysis,
                               DocumentRepository documents, AiProcessingResultRepository results) {
        this.batches = batches;
        this.analysis = analysis;
        this.documents = documents;
        this.results = results;
    }

    @Scheduled(fixedDelayString = "${docflow.batch.poll-ms:2000}")
    public void processNext() {
        var optional = batches.claimOne();
        if (optional.isEmpty()) return;
        var claim = optional.get();
        try {
            Document document = documents.findById(claim.documentId()).orElseThrow();
            var existing = results.findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(
                    claim.documentId(), document.getFile().getId());
            if (existing.isPresent() && completed(existing.get())) {
                batches.complete(claim, Boolean.TRUE.equals(existing.get().getReviewRequired())
                        ? "REVIEW" : "READY", "Анализ уже завершён");
                return;
            }
            if (document.getStatus() == DocumentStatus.AI_PROCESSING) {
                document.setStatus(DocumentStatus.PROCESSING_FAILED);
                documents.save(document);
            }
            var response = analysis.analyze(claim.documentId());
            batches.complete(claim, Boolean.TRUE.equals(response.getReviewRequired())
                    ? "REVIEW" : "READY", "Анализ завершён");
        } catch (RuntimeException exception) {
            log.warn("Не удалось обработать элемент пакета {} (попытка {})", claim.itemId(), claim.attempts(), exception);
            batches.fail(claim, exception);
        }
    }

    private boolean completed(AiProcessingResult result) {
        return result.getProcessingStatus() == AiProcessingStatus.SUCCESS
                || result.getProcessingStatus() == AiProcessingStatus.OCR_REQUIRED;
    }
}
