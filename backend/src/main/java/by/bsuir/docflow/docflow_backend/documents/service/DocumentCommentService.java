package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.dto.DocumentCommentRequest;
import by.bsuir.docflow.docflow_backend.documents.dto.DocumentCommentResponse;
import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentComment;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentAuditEventType;
import by.bsuir.docflow.docflow_backend.exception.DocumentNotFoundException;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentCommentRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.notifications.model.enums.NotificationType;
import by.bsuir.docflow.docflow_backend.notifications.service.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** получает и добавляет комментарии к доступному документу. */
@Service
public class DocumentCommentService {

    private final DocumentRepository documentRepository;
    private final DocumentCommentRepository documentCommentRepository;
    private final AppUserRepository appUserRepository;
    private final DocumentAccessService documentAccessService;
    private final DocumentAuditService documentAuditService;
    private final NotificationService notificationService;
    private static final Pattern MENTION = Pattern.compile("(?<![\\p{L}\\p{N}_.-])@([\\p{L}\\p{N}_.-]{1,100})");

    public DocumentCommentService(
            DocumentRepository documentRepository,
            DocumentCommentRepository documentCommentRepository,
            AppUserRepository appUserRepository,
            DocumentAccessService documentAccessService,
            DocumentAuditService documentAuditService,
            NotificationService notificationService
    ) {
        this.documentRepository =
                documentRepository;

        this.documentCommentRepository =
                documentCommentRepository;

        this.appUserRepository =
                appUserRepository;

        this.documentAccessService =
                documentAccessService;

        this.documentAuditService =
                documentAuditService;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public List<DocumentCommentResponse> getComments(
            Long documentId
    ) {

        Document document =
                getAccessibleDocument(
                        documentId
                );

        return documentCommentRepository
                .findByDocument_IdOrderByCreatedAtAsc(
                        document.getId()
                )
                .stream()
                .map(
                        this::toResponse
                )
                .toList();
    }

    @Transactional
    /** сохраняет комментарий пользователя к документу. */
    public DocumentCommentResponse addComment(
            Long documentId,
            DocumentCommentRequest request
    ) {

        Document document =
                getAccessibleDocument(
                        documentId
                );

        String comment =
                normalizeComment(
                        request
                );

        validateComment(
                comment
        );

        AppUser currentUser =
                resolveCurrentUser();

        if (request.pageNumber() != null && request.pageNumber() < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Номер страницы должен быть положительным");
        }

        DocumentComment parent = null;
        if (request.parentCommentId() != null) {
            parent = documentCommentRepository.findById(request.parentCommentId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Недопустимый ответ на комментарий"));
            if (!document.getId().equals(parent.getDocument().getId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Недопустимый ответ на комментарий");
            }
        }

        Map<Long, AppUser> recipients = new LinkedHashMap<>();
        var matcher = MENTION.matcher(comment);
        while (matcher.find()) {
            AppUser recipient = appUserRepository.findByLogin(matcher.group(1))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Недопустимое упоминание"));
            if (!documentAccessService.canAccess(document, recipient)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Недопустимое упоминание");
            }
            if (!recipient.getId().equals(currentUser.getId())) {
                recipients.put(recipient.getId(), recipient);
            }
        }
        if (parent != null && !parent.getUser().getId().equals(currentUser.getId())
                && documentAccessService.canAccess(document, parent.getUser())) {
            recipients.putIfAbsent(parent.getUser().getId(), parent.getUser());
        }

        DocumentComment entity =
                new DocumentComment();

        entity.setDocument(
                document
        );

        entity.setUser(
                currentUser
        );

        entity.setComment(
                comment
        );
        entity.setParentComment(parent);
        entity.setPageNumber(request.pageNumber() != null ? request.pageNumber()
                : parent != null ? parent.getPageNumber() : null);

        DocumentComment saved =
                documentCommentRepository.save(
                        entity
                );

        String route = "/documents/" + document.getId()
                + (saved.getPageNumber() == null ? "?comment=" : "?page=" + saved.getPageNumber() + "&comment=")
                + saved.getId();
        for (AppUser recipient : recipients.values()) {
            NotificationType type = parent != null && recipient.getId().equals(parent.getUser().getId())
                    ? NotificationType.DOCUMENT_COMMENT_REPLY : NotificationType.DOCUMENT_COMMENT_MENTION;
            notificationService.createNotification(recipient, document, type,
                    type == NotificationType.DOCUMENT_COMMENT_REPLY ? "Ответ на ваш комментарий" : "Вас упомянули в комментарии",
                    currentUser.getFullName() + " оставил комментарий к документу", route,
                    "Открыть обсуждение", "comment:" + saved.getId() + ":user:" + recipient.getId());
        }

        documentAuditService.recordUserEvent(
                document,
                DocumentAuditEventType.COMMENT_ADDED,
                "Добавлен комментарий к документу",
                comment
        );

        return toResponse(
                saved
        );
    }

    private Document getAccessibleDocument(
            Long documentId
    ) {

        Document document =
                documentRepository
                        .findById(documentId)
                        .orElseThrow(
                                () ->
                                        new DocumentNotFoundException(
                                                "Документ с ID "
                                                        + documentId
                                                        + " не найден"
                                        )
                        );

        documentAccessService.requireAccess(
                document
        );

        return document;
    }

    private DocumentCommentResponse toResponse(
            DocumentComment comment
    ) {

        return new DocumentCommentResponse(
                comment.getId(),
                comment.getDocument().getId(),
                comment.getUser().getId(),
                comment.getUser().getFullName(),
                comment.getComment(),
                comment.getCreatedAt(),
                comment.getParentComment() == null ? null : comment.getParentComment().getId(),
                comment.getPageNumber()
        );
    }


    private String normalizeComment(
            DocumentCommentRequest request
    ) {

        if (
                request == null
                        || request.comment() == null
        ) {
            return null;
        }

        String normalized =
                request.comment()
                        .trim();

        return normalized.isEmpty()
                ? null
                : normalized;
    }

    private void validateComment(
            String comment
    ) {

        if (
                comment == null
                        || comment.isBlank()
        ) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Комментарий не может быть пустым"
            );
        }

        if (
                comment.length() > 2000
        ) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Комментарий не должен превышать 2000 символов"
            );
        }
    }

    private AppUser resolveCurrentUser() {

        Authentication authentication =
                SecurityContextHolder
                        .getContext()
                        .getAuthentication();

        if (
                authentication == null
                        || !authentication.isAuthenticated()
        ) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Пользователь не авторизован"
            );
        }

        return appUserRepository
                .findByLogin(
                        authentication.getName()
                )
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.UNAUTHORIZED,
                                        "Текущий пользователь не найден"
                                )
                );
    }
}
