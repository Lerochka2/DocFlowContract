package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.documents.dto.ChangeProposalDecisionRequest;
import by.bsuir.docflow.docflow_backend.documents.dto.CreateChangeProposalRequest;
import by.bsuir.docflow.docflow_backend.documents.dto.DocumentChangeProposalResponse;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentChangeProposal;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentVersion;
import by.bsuir.docflow.docflow_backend.documents.model.enums.ChangeProposalStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentAuditEventType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentChangeProposalRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentVersionRepository;
import by.bsuir.docflow.docflow_backend.exception.DocumentNotFoundException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** управляет предложениями правок, сохраняя исходные PDF без изменения. */
@Service
public class DocumentChangeProposalService {
    private static final Set<String> REVIEWER_ROLES = Set.of(
            "ROLE_ADMIN", "ROLE_LAWYER", "ROLE_CONTRACT_MANAGER");

    private final DocumentRepository documents;
    private final DocumentVersionRepository versions;
    private final DocumentChangeProposalRepository proposals;
    private final AppUserRepository users;
    private final DocumentAccessService access;
    private final DocumentAuditService audit;

    public DocumentChangeProposalService(DocumentRepository documents,
                                         DocumentVersionRepository versions,
                                         DocumentChangeProposalRepository proposals,
                                         AppUserRepository users,
                                         DocumentAccessService access,
                                         DocumentAuditService audit) {
        this.documents = documents;
        this.versions = versions;
        this.proposals = proposals;
        this.users = users;
        this.access = access;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<DocumentChangeProposalResponse> list(Long documentId) {
        Document document = accessibleDocument(documentId);
        return proposals.findByDocument_IdOrderByCreatedAtAscIdAsc(document.getId())
                .stream().map(this::toResponse).toList();
    }

    /** сохраняет предложение только для редакции PDF, которая сейчас открыта в карточке. */
    @Transactional
    public DocumentChangeProposalResponse create(Long documentId, CreateChangeProposalRequest request) {
        Document document = documents.findByIdForUpdate(documentId)
                .orElseThrow(() -> new DocumentNotFoundException("Документ не найден"));
        access.requireAccess(document);
        if (request == null || request.versionId() == null) {
            throw badRequest("Выберите версию PDF");
        }
        DocumentVersion version = versions.findById(request.versionId())
                .orElseThrow(() -> badRequest("Версия PDF не найдена"));
        if (!document.getId().equals(version.getDocument().getId())) {
            throw badRequest("Версия принадлежит другому документу");
        }
        if (document.getFile() == null || version.getFile() == null
                || !document.getFile().getId().equals(version.getFile().getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Версия PDF устарела. Обновите карточку документа");
        }
        if (request.pageNumber() == null || request.pageNumber() < 1 || request.pageNumber() > 1000) {
            throw badRequest("Укажите номер страницы от 1 до 1000");
        }
        String original = requiredText(request.originalText(), 2000, "Исходный фрагмент");
        String proposed = requiredText(request.proposedText(), 4000, "Предлагаемый текст");
        String reason = requiredText(request.reason(), 1000, "Причина правки");
        int pageCount = pdfPageCount(version);
        if (request.pageNumber() > pageCount) {
            throw badRequest("В этой версии PDF только " + pageCount + " стр. Проверьте номер страницы");
        }

        DocumentChangeProposal entity = new DocumentChangeProposal();
        entity.setDocument(document);
        entity.setVersion(version);
        entity.setPageNumber(request.pageNumber());
        entity.setOriginalText(original);
        entity.setProposedText(proposed);
        entity.setReason(reason);
        entity.setAuthor(currentUser());
        DocumentChangeProposal saved = proposals.save(entity);
        audit.recordUserEvent(document, DocumentAuditEventType.CHANGE_PROPOSED,
                "Предложена правка к версии " + version.getVersionNumber(), "Правка № " + saved.getId());
        return toResponse(saved);
    }

    /** фиксирует одно решение по правке; повторно изменить его нельзя. */
    @Transactional
    public DocumentChangeProposalResponse decide(Long documentId, Long proposalId,
                                                  ChangeProposalDecisionRequest request) {
        Document document = accessibleDocument(documentId);
        requireReviewerRole();
        DocumentChangeProposal proposal = proposals.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Правка не найдена"));
        if (!document.getId().equals(proposal.getDocument().getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Правка не найдена");
        }
        if (proposal.getStatus() != ChangeProposalStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Решение по правке уже принято");
        }
        ChangeProposalStatus decision;
        try {
            decision = ChangeProposalStatus.valueOf(request == null ? "" : request.decision());
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw badRequest("Выберите решение: принять или отклонить");
        }
        if (decision == ChangeProposalStatus.PENDING) {
            throw badRequest("Выберите решение: принять или отклонить");
        }
        String comment = optionalText(request.comment(), 1000, "Комментарий к решению");
        if (decision == ChangeProposalStatus.REJECTED && comment == null) {
            throw badRequest("При отклонении укажите причину");
        }
        proposal.setStatus(decision);
        proposal.setReviewer(currentUser());
        proposal.setReviewComment(comment);
        proposal.setReviewedAt(LocalDateTime.now());
        DocumentChangeProposal saved = proposals.save(proposal);
        audit.recordUserEvent(document,
                decision == ChangeProposalStatus.ACCEPTED
                        ? DocumentAuditEventType.CHANGE_ACCEPTED : DocumentAuditEventType.CHANGE_REJECTED,
                decision == ChangeProposalStatus.ACCEPTED ? "Правка принята" : "Правка отклонена",
                "Правка № " + saved.getId());
        return toResponse(saved);
    }

    private Document accessibleDocument(Long documentId) {
        Document document = documents.findById(documentId)
                .orElseThrow(() -> new DocumentNotFoundException("Документ не найден"));
        access.requireAccess(document);
        return document;
    }

    private int pdfPageCount(DocumentVersion version) {
        try (PDDocument pdf = Loader.loadPDF(Path.of(version.getFile().getStoragePath()).toFile())) {
            return pdf.getNumberOfPages();
        } catch (IOException | RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Не удалось прочитать страницы текущего PDF", exception);
        }
    }

    private void requireReviewerRole() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getAuthorities().stream()
                .noneMatch(authority -> REVIEWER_ROLES.contains(authority.getAuthority()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Недостаточно прав для решения по правке");
        }
    }

    private AppUser currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Пользователь не авторизован");
        }
        return users.findByLogin(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        "Текущий пользователь не найден"));
    }

    private String requiredText(String value, int maxLength, String label) {
        String text = optionalText(value, maxLength, label);
        if (text == null) throw badRequest(label + " не может быть пустым");
        return text;
    }

    private String optionalText(String value, int maxLength, String label) {
        String text = value == null ? null : value.trim();
        if (text == null || text.isEmpty()) return null;
        if (text.length() > maxLength) throw badRequest(label + " слишком длинный");
        return text;
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private DocumentChangeProposalResponse toResponse(DocumentChangeProposal proposal) {
        AppUser reviewer = proposal.getReviewer();
        return new DocumentChangeProposalResponse(proposal.getId(), proposal.getDocument().getId(),
                proposal.getVersion().getId(), proposal.getVersion().getVersionNumber(),
                proposal.getPageNumber(), proposal.getOriginalText(), proposal.getProposedText(),
                proposal.getReason(), proposal.getStatus().name(), proposal.getAuthor().getId(),
                proposal.getAuthor().getFullName(), proposal.getCreatedAt(),
                reviewer == null ? null : reviewer.getId(), reviewer == null ? null : reviewer.getFullName(),
                proposal.getReviewComment(), proposal.getReviewedAt());
    }
}
