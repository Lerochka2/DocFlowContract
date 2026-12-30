package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.documents.dto.CreateChangeProposalRequest;
import by.bsuir.docflow.docflow_backend.documents.dto.ChangeProposalDecisionRequest;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentChangeProposal;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentVersion;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentChangeProposalRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentVersionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.nio.file.Path;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DocumentChangeProposalServiceTest {
    @TempDir Path tempDir;
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final DocumentVersionRepository versions = mock(DocumentVersionRepository.class);
    private final DocumentChangeProposalRepository proposals = mock(DocumentChangeProposalRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final DocumentAccessService access = mock(DocumentAccessService.class);
    private final DocumentAuditService audit = mock(DocumentAuditService.class);
    private final DocumentChangeProposalService service = new DocumentChangeProposalService(
            documents, versions, proposals, users, access, audit);

    @AfterEach void clearContext() { SecurityContextHolder.clearContext(); }

    @Test void createsProposalOnlyForCurrentVersionAndRecordsAudit() throws IOException {
        var document = document(42L, 101L);
        attachPdf(document, 2);
        var version = version(document, 11L, 101L);
        when(documents.findByIdForUpdate(42L)).thenReturn(Optional.of(document));
        when(versions.findById(11L)).thenReturn(Optional.of(version));
        user("operator", "ROLE_DOCUMENT_OPERATOR");
        when(proposals.save(any())).thenAnswer(invocation -> {
            DocumentChangeProposal saved = invocation.getArgument(0);
            saved.setId(9L);
            saved.prePersist();
            return saved;
        });

        var result = service.create(42L, new CreateChangeProposalRequest(
                11L, 2, "Оплата через 3 дня", "Оплата через 10 дней", "Нужен срок на проверку"));

        assertEquals(11L, result.versionId());
        assertEquals(2, result.pageNumber());
        assertEquals("PENDING", result.status());
        verify(access).requireAccess(document);
        verify(audit).recordUserEvent(eq(document), any(), contains("правк"), any());
    }

    @Test void rejectsStaleAndForeignVersions() {
        var document = document(42L, 102L);
        when(documents.findByIdForUpdate(42L)).thenReturn(Optional.of(document));
        var oldVersion = version(document, 11L, 101L);
        when(versions.findById(11L)).thenReturn(Optional.of(oldVersion));
        user("operator", "ROLE_DOCUMENT_OPERATOR");
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.create(42L, request(11L))).getStatusCode());

        var foreign = version(document(99L, 201L), 12L, 201L);
        when(versions.findById(12L)).thenReturn(Optional.of(foreign));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.create(42L, request(12L))).getStatusCode());
        verify(proposals, never()).save(any());
    }

    @Test void rejectsInvalidPageAndEmptyWording() {
        var document = document(42L, 101L);
        when(documents.findByIdForUpdate(42L)).thenReturn(Optional.of(document));
        var currentVersion = version(document, 11L, 101L);
        when(versions.findById(11L)).thenReturn(Optional.of(currentVersion));
        user("operator", "ROLE_DOCUMENT_OPERATOR");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.create(42L, new CreateChangeProposalRequest(11L, 0, "было", "стало", "причина"))).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.create(42L, new CreateChangeProposalRequest(11L, 1, " ", "стало", "причина"))).getStatusCode());
        verify(proposals, never()).save(any());
    }

    @Test void rejectsPageBeyondActualPdf() throws IOException {
        var document = document(42L, 101L);
        attachPdf(document, 2);
        when(documents.findByIdForUpdate(42L)).thenReturn(Optional.of(document));
        var currentVersion = version(document, 11L, 101L);
        when(versions.findById(11L)).thenReturn(Optional.of(currentVersion));
        user("operator", "ROLE_DOCUMENT_OPERATOR");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.create(42L, new CreateChangeProposalRequest(
                        11L, 3, "было", "стало", "причина"))).getStatusCode());
        verify(proposals, never()).save(any());
    }

    @Test void onlyReviewerCanDecideAndCannotDecideTwice() {
        var document = document(42L, 101L);
        var proposal = new DocumentChangeProposal();
        proposal.setId(9L);
        proposal.setDocument(document);
        proposal.setVersion(version(document, 11L, 101L));
        proposal.setPageNumber(1);
        proposal.setOriginalText("было");
        proposal.setProposedText("стало");
        proposal.setReason("причина");
        proposal.setAuthor(mock(AppUser.class));
        proposal.prePersist();
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        when(proposals.findByIdForUpdate(9L)).thenReturn(Optional.of(proposal));
        when(proposals.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        user("operator", "ROLE_DOCUMENT_OPERATOR");
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.decide(42L, 9L, new ChangeProposalDecisionRequest("ACCEPTED", null))).getStatusCode());
        user("lawyer", "ROLE_LAWYER");
        assertEquals("ACCEPTED", service.decide(42L, 9L,
                new ChangeProposalDecisionRequest("ACCEPTED", "Согласовано")).status());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.decide(42L, 9L, new ChangeProposalDecisionRequest("REJECTED", "Нет"))).getStatusCode());
        verify(proposals, times(1)).save(any());
    }

    @Test void listingRequiresDocumentAccess() {
        var document = document(42L, 101L);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        when(proposals.findByDocument_IdOrderByCreatedAtAscIdAsc(42L)).thenReturn(List.of());
        assertTrue(service.list(42L).isEmpty());
        verify(access).requireAccess(document);
    }

    private CreateChangeProposalRequest request(long versionId) {
        return new CreateChangeProposalRequest(versionId, 1, "было", "стало", "причина");
    }

    private void attachPdf(Document document, int pages) throws IOException {
        Path path = tempDir.resolve("document.pdf");
        try (PDDocument pdf = new PDDocument()) {
            for (int index = 0; index < pages; index++) pdf.addPage(new PDPage());
            pdf.save(path.toFile());
        }
        when(document.getFile().getStoragePath()).thenReturn(path.toString());
    }

    private Document document(long id, long fileId) {
        var document = mock(Document.class);
        var file = mock(StoredFile.class);
        when(document.getId()).thenReturn(id);
        when(file.getId()).thenReturn(fileId);
        when(document.getFile()).thenReturn(file);
        return document;
    }

    private DocumentVersion version(Document document, long id, long fileId) {
        var version = mock(DocumentVersion.class);
        var file = mock(StoredFile.class);
        when(version.getId()).thenReturn(id);
        when(version.getDocument()).thenReturn(document);
        when(file.getId()).thenReturn(fileId);
        when(file.getStoragePath()).thenAnswer(invocation -> document.getFile().getStoragePath());
        when(version.getFile()).thenReturn(file);
        when(version.getVersionNumber()).thenReturn(1);
        return version;
    }

    private void user(String login, String authority) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                login, "", List.of(new SimpleGrantedAuthority(authority))));
        var user = mock(AppUser.class);
        when(user.getId()).thenReturn(7L);
        when(user.getFullName()).thenReturn(login);
        when(users.findByLogin(login)).thenReturn(Optional.of(user));
    }
}
