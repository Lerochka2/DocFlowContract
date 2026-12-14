package by.bsuir.docflow.docflow_backend.sed.dto;

import java.time.LocalDateTime;

/** передаёт результат передачи документа в СЭД. */
public record SedDispatchResponse(
        Long dispatchId,
        Long documentId,
        String documentType,
        String documentStatus,
        String dispatchStatus,
        String externalDocumentId,
        String responseMessage,
        LocalDateTime sentAt
) {
}