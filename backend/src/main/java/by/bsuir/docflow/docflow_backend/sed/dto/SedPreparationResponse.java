package by.bsuir.docflow.docflow_backend.sed.dto;

import java.time.LocalDate;

/** передаёт результат проверки готовности документа к СЭД. */
public record SedPreparationResponse(
        Long documentId,
        String documentType,
        String status,
        String documentNumber,
        LocalDate documentDate,
        String subject,
        String routingTarget
) {
}