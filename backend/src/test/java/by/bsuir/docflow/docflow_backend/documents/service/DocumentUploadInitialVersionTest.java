package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentVersion;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentVersionRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.StoredFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** проверяет создание исходной версии при новой загрузке PDF. */
class DocumentUploadInitialVersionTest {
    @TempDir Path storage;

    @Test void newUploadCreatesVersionOneWithSameFileAndAuthor() {
        var files = mock(StoredFileRepository.class);
        var documents = mock(DocumentRepository.class);
        var versions = mock(DocumentVersionRepository.class);
        var users = mock(AppUserRepository.class);
        var author = mock(AppUser.class);
        when(users.findById(7L)).thenReturn(Optional.of(author));
        when(files.findFirstBySha256Checksum(any())).thenReturn(Optional.empty());
        when(files.save(any())).thenAnswer(call -> {
            StoredFile saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 101L);
            return saved;
        });
        when(documents.save(any())).thenAnswer(call -> {
            Document saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 42L);
            return saved;
        });
        when(versions.save(any())).thenAnswer(call -> call.getArgument(0));
        var service = new DocumentService(files, documents, versions, users,
                mock(DocumentAccessService.class), mock(DocumentAuditService.class), storage.toString());
        var file = new MockMultipartFile("file", "test.pdf", "application/pdf", "%PDF-1.7\n%%EOF".getBytes());

        var result = service.upload(file, 7L);

        assertEquals(42L, result.getDocumentId());
        var captured = org.mockito.ArgumentCaptor.forClass(DocumentVersion.class);
        verify(versions).save(captured.capture());
        assertEquals(1, captured.getValue().getVersionNumber());
        assertSame(author, captured.getValue().getCreatedBy());
        assertSame(captured.getValue().getDocument().getFile(), captured.getValue().getFile());
    }
}
