package by.bsuir.docflow.docflow_backend.obligations;

import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentPageText;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentLinkRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentAccessService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentPageTextService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ObligationServiceTest {
    private final ObligationRepository repository = mock(ObligationRepository.class);
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final DocumentLinkRepository links = mock(DocumentLinkRepository.class);
    private final DocumentAccessService access = mock(DocumentAccessService.class);
    private final DocumentPageTextService pages = mock(DocumentPageTextService.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final ObligationService service = new ObligationService(repository, documents, links, access,
            pages, new ObligationTextExtractor(), users);

    @AfterEach void clearSecurity() { SecurityContextHolder.clearContext(); }

    @Test
    void scanCreatesUnconfirmedCandidateOnceWithPdfEvidence() {
        Document contract = document(42, 7, DocumentType.CONTRACT);
        when(documents.findById(42L)).thenReturn(Optional.of(contract));
        when(pages.listCurrentPages(contract)).thenReturn(List.of(page(2, "Оплата производится до 15.03.2027.")));
        when(repository.findBySourceDocumentIdAndSourceFileIdOrderByIdAsc(42L, 7L)).thenReturn(List.of());

        service.scan(42L);

        verify(repository).saveAll(argThat(items -> {
            var candidate = ((List<ContractObligation>) items).getFirst();
            return candidate.getKind() == ObligationKind.PAYMENT
                    && candidate.getStatus() == ObligationStatus.PROPOSED
                    && candidate.getPageNumber() == 2
                    && candidate.getSourceFileId() == 7L
                    && candidate.getDueDate().equals(LocalDate.of(2027, 3, 15));
        }));
        verify(access).requireAccess(contract);
    }

    @Test
    void cannotConfirmProposalFromPreviousPdfVersion() {
        Document contract = document(42, 8, DocumentType.CONTRACT);
        var candidate = candidate(11, contract, 7, ObligationKind.PAYMENT);
        when(documents.findById(42L)).thenReturn(Optional.of(contract));
        when(repository.findById(11L)).thenReturn(Optional.of(candidate));
        asSpecialist();

        assertThrows(ResponseStatusException.class,
                () -> service.confirm(42L, 11L, new ConfirmObligationRequest(LocalDate.of(2027, 3, 15), null)));
        verify(repository, never()).save(any());
    }

    @Test
    void amendmentDoesNotSupersedeOldTaskUntilExplicitConfirmation() {
        Document contract = document(42, 7, DocumentType.CONTRACT);
        Document amendment = document(43, 9, DocumentType.AMENDMENT_CHANGE);
        var old = candidate(11, contract, 7, ObligationKind.PAYMENT);
        old.setStatus(ObligationStatus.CONFIRMED);
        var proposed = candidate(12, amendment, 9, ObligationKind.PAYMENT);
        proposed.setContractDocument(contract);
        when(documents.findById(43L)).thenReturn(Optional.of(amendment));
        when(repository.findById(12L)).thenReturn(Optional.of(proposed));
        when(repository.findById(11L)).thenReturn(Optional.of(old));
        when(repository.save(any(ContractObligation.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(users.findByLogin("operator")).thenReturn(Optional.of(new AppUser()));
        asSpecialist();

        service.confirm(43L, 12L, new ConfirmObligationRequest(LocalDate.of(2027, 4, 1), 11L));

        assertEquals(ObligationStatus.CONFIRMED, proposed.getStatus());
        assertEquals(ObligationStatus.SUPERSEDED, old.getStatus());
        assertEquals(old, proposed.getSupersedes());
        verify(repository).save(proposed);
    }

    @Test
    void readerCannotAcceptExtractedDeadline() {
        Document contract = document(42, 7, DocumentType.CONTRACT);
        var candidate = candidate(11, contract, 7, ObligationKind.PAYMENT);
        when(documents.findById(42L)).thenReturn(Optional.of(contract));
        when(repository.findById(11L)).thenReturn(Optional.of(candidate));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "viewer", "", List.of(new SimpleGrantedAuthority("ROLE_VIEWER"))));
        assertThrows(ResponseStatusException.class,
                () -> service.confirm(42L, 11L, new ConfirmObligationRequest(LocalDate.of(2027, 3, 15), null)));
    }

    private void asSpecialist() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "operator", "", List.of(new SimpleGrantedAuthority("ROLE_DOCUMENT_OPERATOR"))));
    }

    private DocumentPageText page(int pageNumber, String text) {
        var page = new DocumentPageText();
        page.setPageNumber(pageNumber); page.setText(text); return page;
    }

    private Document document(long id, long fileId, DocumentType type) {
        var document = new Document();
        ReflectionTestUtils.setField(document, "id", id);
        var file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", fileId);
        document.setFile(file); document.setDocumentType(type);
        return document;
    }

    private ContractObligation candidate(long id, Document source, long fileId, ObligationKind kind) {
        var candidate = new ContractObligation();
        ReflectionTestUtils.setField(candidate, "id", id);
        candidate.setSourceDocument(source); candidate.setContractDocument(source);
        candidate.setSourceFileId(fileId); candidate.setKind(kind);
        candidate.setStatus(ObligationStatus.PROPOSED);
        return candidate;
    }
}
