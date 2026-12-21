package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DocumentMetadataAmountTest {
    @Test
    void readsWholeUngroupedAmountInsteadOfFirstThreeDigits() {
        Document document = new Document();
        document.setDocumentType(DocumentType.CONTRACT);

        new DocumentMetadataExtractionService().enrichFromRecognizedText(document,
                "Договор № 1. Сумма составляет 150000 BYN.");

        assertEquals(new BigDecimal("150000"), document.getAmount());
    }

    @Test
    void stillReadsAmountWithThousandsSeparator() {
        Document document = new Document();
        document.setDocumentType(DocumentType.CONTRACT);

        new DocumentMetadataExtractionService().enrichFromRecognizedText(document,
                "Договор № 1. Сумма составляет 150 000,50 BYN.");

        assertEquals(new BigDecimal("150000.50"), document.getAmount());
    }
}
