package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.dto.DocumentWorkspaceItemResponse;
import by.bsuir.docflow.docflow_backend.documents.dto.DocumentWorkspacePageResponse;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentPageText;
import by.bsuir.docflow.docflow_backend.documents.model.enums.ContractExpirationStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.RoutingTarget;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** ищет и фильтрует документы для рабочего списка пользователя. */
@Service
public class DocumentWorkspaceService {

    private final DocumentRepository documentRepository;
    private final DocumentAccessService documentAccessService;
    private final ContractExpirationService contractExpirationService;
    private final DocumentPageTextService documentPageTextService;

    public DocumentWorkspaceService(
            DocumentRepository documentRepository,
            DocumentAccessService documentAccessService,
            ContractExpirationService contractExpirationService,
            DocumentPageTextService documentPageTextService
    ) {
        this.documentRepository =
                documentRepository;

        this.documentAccessService =
                documentAccessService;

        this.contractExpirationService =
                contractExpirationService;

        this.documentPageTextService = documentPageTextService;
    }

    @Transactional(readOnly = true)
    /** выбирает доступные документы по поиску и фильтрам. */
    public DocumentWorkspacePageResponse search(
            String query,
            String type,
            String status,
            String expirationStatus,
            int page,
            int size
    ) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Page must be nonnegative and size between 1 and 100");
        }

        DocumentType documentType =
                parseDocumentType(
                        type
                );

        DocumentStatus documentStatus =
                parseDocumentStatus(
                        status
                );

        ContractExpirationStatus parsedExpirationStatus =
                parseExpirationStatus(
                        expirationStatus
                );

        String normalizedQuery =
                normalizeSearchQuery(
                        query
                );

        SearchScope scope = currentSearchScope();
        LocalDate today = LocalDate.now();
        Page<Document> matches = documentRepository.searchWorkspace(
                scope.allDocuments(), scope.routingTarget(), documentType, documentStatus,
                parsedExpirationStatus == null ? null : parsedExpirationStatus.name(),
                normalizedQuery, normalizedQuery != null && normalizedQuery.length() >= 2
                        && normalizedQuery.length() <= 120,
                today, today.plusDays(30),
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")));

        List<Document> visiblePage = matches.getContent();
        // PDF excerpts are fetched only for IDs already authorized and paginated by the query.
        Map<Long, DocumentPageText> pageMatches = findPageMatches(visiblePage, normalizedQuery);
        List<DocumentWorkspaceItemResponse> items = visiblePage.stream()
                .map(document -> toResponse(document, pageMatches.get(document.getId()), normalizedQuery))
                .toList();
        return new DocumentWorkspacePageResponse(items, matches.getTotalElements(), page, size);
    }

    private SearchScope currentSearchScope() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Нет доступа к документам");
        }
        var authorities = authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority()).toList();
        if (authorities.contains("ROLE_ADMIN") || authorities.contains("ROLE_DOCUMENT_OPERATOR")) {
            return new SearchScope(true, null);
        }
        if (authorities.contains("ROLE_LAWYER")) return new SearchScope(false, RoutingTarget.LAWYER);
        if (authorities.contains("ROLE_CONTRACT_MANAGER")) {
            return new SearchScope(false, RoutingTarget.CONTRACT_MANAGER);
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Для текущей роли доступ к документам не настроен");
    }

    private record SearchScope(boolean allDocuments, RoutingTarget routingTarget) { }

    private Map<Long, DocumentPageText> findPageMatches(List<Document> documents, String query) {
        // короткий/очень длинный ввод по-прежнему ищется по реквизитам без дорогого чтения PDF.
        if (query == null || query.length() < 2 || query.length() > 120 || documents.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = documents.stream().map(Document::getId).filter(Objects::nonNull).toList();
        if (ids.isEmpty()) return Map.of();
        Map<Long, Document> byId = documents.stream()
                .filter(document -> document.getId() != null)
                .collect(Collectors.toMap(Document::getId, Function.identity()));
        return documentPageTextService.findFirstMatchesForCurrentFiles(ids, query).stream()
                .filter(page -> page.getDocument() != null)
                .filter(page -> page.getText() != null
                        && page.getText().toLowerCase(Locale.ROOT).contains(query))
                .filter(page -> {
                    Document current = byId.get(page.getDocument().getId());
                    return current != null && current.getFile() != null
                            && Objects.equals(page.getSourceFileId(), current.getFile().getId());
                })
                .collect(Collectors.toMap(page -> page.getDocument().getId(), Function.identity(),
                        (first, ignored) -> first));
    }

    private String normalizeSearchQuery(
            String value
    ) {

        if (value == null) {
            return null;
        }

        String normalized =
                value
                        .trim()
                        .toLowerCase(
                                Locale.ROOT
                        );

        return normalized.isEmpty()
                ? null
                : normalized;
    }

    private DocumentType parseDocumentType(
            String value
    ) {

        if (
                value == null
                        || value.isBlank()
        ) {
            return null;
        }

        try {

            return DocumentType.valueOf(
                    value
                            .trim()
                            .toUpperCase(
                                    Locale.ROOT
                            )
            );

        } catch (
                IllegalArgumentException exception
        ) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Неизвестный тип документа: "
                            + value
            );
        }
    }

    private DocumentStatus parseDocumentStatus(
            String value
    ) {

        if (
                value == null
                        || value.isBlank()
        ) {
            return null;
        }

        try {

            return DocumentStatus.valueOf(
                    value
                            .trim()
                            .toUpperCase(
                                    Locale.ROOT
                            )
            );

        } catch (
                IllegalArgumentException exception
        ) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Неизвестный статус документа: "
                            + value
            );
        }
    }

    private ContractExpirationStatus parseExpirationStatus(
            String value
    ) {

        if (
                value == null
                        || value.isBlank()
        ) {
            return null;
        }

        try {

            return ContractExpirationStatus.valueOf(
                    value
                            .trim()
                            .toUpperCase(
                                    Locale.ROOT
                            )
            );

        } catch (
                IllegalArgumentException exception
        ) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Неизвестный статус срока действия: "
                            + value
            );
        }
    }

    private DocumentWorkspaceItemResponse toResponse(
            Document document,
            DocumentPageText matchingPage,
            String query
    ) {

        ContractExpirationService.ExpirationInfo expirationInfo =
                contractExpirationService
                        .calculate(
                                document
                        );

        return new DocumentWorkspaceItemResponse(
                document.getId(),

                document.getFile() == null
                        ? null
                        : document.getFile().getId(),

                document.getFile() == null
                        ? null
                        : document.getFile()
                                .getOriginalName(),

                document.getDocumentType() == null
                        ? null
                        : document.getDocumentType()
                                .name(),

                document.getStatus() == null
                        ? null
                        : document.getStatus()
                                .name(),

                document.getDocumentNumber(),
                document.getDocumentDate(),
                document.getSubject(),
                document.getAmount(),
                document.getCurrency(),

                expirationInfo.status() == null
                        ? null
                        : expirationInfo.status().name(),

                expirationInfo.daysUntilExpiration(),

                document.getCreatedAt(),
                document.getUpdatedAt(),
                matchingPage == null ? null : matchingPage.getPageNumber(),
                matchingPage == null ? null : buildExcerpt(matchingPage.getText(), query)
        );
    }

    private String buildExcerpt(String text, String query) {
        if (text == null || query == null) return null;
        int match = text.toLowerCase(Locale.ROOT).indexOf(query);
        if (match < 0) return null;
        int start = Math.max(0, match - 75);
        int end = Math.min(text.length(), match + query.length() + 100);
        String excerpt = text.substring(start, end).replaceAll("\\s+", " ").trim();
        return (start > 0 ? "…" : "") + excerpt + (end < text.length() ? "…" : "");
    }
}
