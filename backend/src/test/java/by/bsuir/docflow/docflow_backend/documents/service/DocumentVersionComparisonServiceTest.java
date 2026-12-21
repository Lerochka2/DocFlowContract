package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.client.AiClient;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentVersion;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentVersionRepository;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiAnalyzeResponse;
import by.bsuir.docflow.docflow_backend.intelligence.repository.ContractRiskAnalysisRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DocumentVersionComparisonServiceTest {
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final DocumentVersionRepository versions = mock(DocumentVersionRepository.class);
    private final DocumentAccessService access = mock(DocumentAccessService.class);
    private final AiClient ai = mock(AiClient.class);
    private final ContractRiskAnalysisRepository risks = mock(ContractRiskAnalysisRepository.class);
    private final DocumentVersionComparisonService service = new DocumentVersionComparisonService(
            documents, versions, access, ai, new DocumentMetadataExtractionService(), risks,
            new VersionTextDiffer());

    @Test
    void comparesOcrPagesAndSuggestsChangedAmountWithoutSavingDocument() {
        Document document = document(42L);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        DocumentVersion old = version(document, 1, 101L, "old.pdf");
        DocumentVersion newer = version(document, 2, 102L, "new.pdf");
        when(versions.findById(1L)).thenReturn(Optional.of(old));
        when(versions.findById(2L)).thenReturn(Optional.of(newer));
        when(ai.analyze(Path.of("old.pdf"))).thenReturn(text("Договор № 1. Сумма составляет 100 BYN.", false));
        when(ai.analyze(Path.of("new.pdf"))).thenReturn(text("Договор № 1. Сумма составляет 150 BYN.", true));

        var result = service.compare(42L, 1L, 2L);

        assertTrue(result.newOcrUsed());
        assertEquals("MODIFIED", result.changes().getFirst().kind());
        assertEquals(1, result.changes().getFirst().newPage());
        assertTrue(result.metadataChanges().stream().anyMatch(change ->
                change.field().equals("amount") && change.newValue().equals("150")));
        verify(documents, never()).save(any());
    }

    @Test
    void refusesVersionFromAnotherDocumentBeforeOpeningFiles() {
        Document document = document(42L);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        DocumentVersion old = version(document, 1, 101L, "old.pdf");
        Document otherDocument = document(99L);
        DocumentVersion other = version(otherDocument, 2, 102L, "other.pdf");
        when(versions.findById(1L)).thenReturn(Optional.of(old));
        when(versions.findById(2L)).thenReturn(Optional.of(other));

        assertThrows(ResponseStatusException.class, () -> service.compare(42L, 1L, 2L));
        verifyNoInteractions(ai);
    }

    @Test
    void failsClearlyWhenScanHasNoRecognizedText() {
        Document document = document(42L);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        DocumentVersion old = version(document, 1, 101L, "old.pdf");
        DocumentVersion newer = version(document, 2, 102L, "new.pdf");
        when(versions.findById(1L)).thenReturn(Optional.of(old));
        when(versions.findById(2L)).thenReturn(Optional.of(newer));
        when(ai.analyze(Path.of("old.pdf"))).thenReturn(text("", true));
        when(ai.analyze(Path.of("new.pdf"))).thenReturn(text("Договор", true));

        assertThrows(ResponseStatusException.class, () -> service.compare(42L, 1L, 2L));
    }

    @Test
    void rejectsPartiallyRecognizedScanInsteadOfHidingChanges() {
        Document document = document(42L);
        DocumentVersion old = version(document, 1, 101L, "old.pdf");
        DocumentVersion newer = version(document, 2, 102L, "new.pdf");
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        when(versions.findById(1L)).thenReturn(Optional.of(old));
        when(versions.findById(2L)).thenReturn(Optional.of(newer));
        AiAnalyzeResponse incomplete = text("Договор", true);
        incomplete.setRequiresOcr(true);
        when(ai.analyze(Path.of("old.pdf"))).thenReturn(incomplete);

        assertThrows(ResponseStatusException.class, () -> service.compare(42L, 1L, 2L));
        verify(ai, never()).analyze(Path.of("new.pdf"));
    }

    @Test
    void suggestsChangedValidityButNotAnUncertainDocumentDate() {
        Document document = document(42L);
        DocumentVersion old = version(document, 1, 101L, "old.pdf");
        DocumentVersion newer = version(document, 2, 102L, "new.pdf");
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        when(versions.findById(1L)).thenReturn(Optional.of(old));
        when(versions.findById(2L)).thenReturn(Optional.of(newer));
        when(ai.analyze(Path.of("old.pdf"))).thenReturn(text("Договор № 1. Срок действия до 31.12.2027.", false));
        when(ai.analyze(Path.of("new.pdf"))).thenReturn(text("Договор № 1. Срок действия до 31.12.2028.", false));

        var result = service.compare(42L, 1L, 2L);

        assertTrue(result.metadataChanges().stream().anyMatch(change ->
                change.field().equals("validTo") && change.newValue().equals("2028-12-31")));
        assertTrue(result.metadataChanges().stream().noneMatch(change ->
                change.field().equals("documentDate")));
    }

    private Document document(long id) {
        Document result = mock(Document.class);
        when(result.getId()).thenReturn(id);
        when(result.getDocumentType()).thenReturn(DocumentType.CONTRACT);
        return result;
    }

    private DocumentVersion version(Document document, int number, long fileId, String path) {
        DocumentVersion result = new DocumentVersion();
        StoredFile file = mock(StoredFile.class);
        when(file.getId()).thenReturn(fileId);
        when(file.getStoragePath()).thenReturn(path);
        result.setDocument(document);
        result.setVersionNumber(number);
        result.setFile(file);
        return result;
    }

    private AiAnalyzeResponse text(String value, boolean ocr) {
        AiAnalyzeResponse result = new AiAnalyzeResponse();
        result.setText(value);
        result.setPageTexts(List.of(value));
        result.setOcrUsed(ocr);
        return result;
    }
}
