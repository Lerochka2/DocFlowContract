package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.accounts.model.Role;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.documents.dto.DocumentCommentRequest;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentComment;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentCommentRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.notifications.service.NotificationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DocumentCommentDiscussionTest {
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final DocumentCommentRepository comments = mock(DocumentCommentRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final DocumentAccessService access = mock(DocumentAccessService.class);
    private final DocumentAuditService audit = mock(DocumentAuditService.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final DocumentCommentService service = new DocumentCommentService(
            documents, comments, users, access, audit, notifications);

    @AfterEach void clearAuthentication() { SecurityContextHolder.clearContext(); }

    @Test void replyMustBelongToSameDocument() {
        var document = document(10L);
        var foreign = comment(5L, document(11L), user(2L, "other", "LAWYER"));
        setupAuthor(document);
        when(comments.findById(5L)).thenReturn(Optional.of(foreign));

        var error = assertThrows(ResponseStatusException.class,
                () -> service.addComment(10L, new DocumentCommentRequest("Reply", 5L, 2)));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verify(comments, never()).save(any());
    }

    @Test void inaccessibleMentionDoesNotCreateCommentOrNotification() {
        var document = document(10L);
        setupAuthor(document);
        var recipient = user(3L, "lawyer", "LAWYER");
        when(users.findByLogin("lawyer")).thenReturn(Optional.of(recipient));

        var error = assertThrows(ResponseStatusException.class,
                () -> service.addComment(10L, new DocumentCommentRequest("Please review @lawyer", null, 1)));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verify(comments, never()).save(any());
        verifyNoInteractions(notifications);
    }

    @Test void accessibleMentionAndReplyNotifyOnceWithCommentLink() {
        var document = document(10L);
        setupAuthor(document);
        var recipient = user(3L, "lawyer", "LAWYER");
        when(users.findByLogin("lawyer")).thenReturn(Optional.of(recipient));
        when(access.canAccess(document, recipient)).thenReturn(true);
        when(comments.findById(5L)).thenReturn(Optional.of(comment(5L, document, recipient)));
        when(comments.save(any())).thenAnswer(invocation -> {
            DocumentComment saved = invocation.getArgument(0);
            saved.setId(8L);
            saved.prePersist();
            return saved;
        });

        var result = service.addComment(10L,
                new DocumentCommentRequest("Please review @lawyer @lawyer", 5L, 2));
        assertEquals(5L, result.parentCommentId());
        assertEquals(2, result.pageNumber());
        verify(notifications, times(1)).createNotification(eq(recipient), eq(document), any(), any(), any(),
                eq("/documents/10?page=2&comment=8"), any(), eq("comment:8:user:3"));
    }

    private void setupAuthor(Document document) {
        when(documents.findById(document.getId())).thenReturn(Optional.of(document));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("author", "", List.of()));
        var author = user(1L, "author", "ADMIN");
        when(users.findByLogin("author")).thenReturn(Optional.of(author));
    }

    private Document document(long id) {
        var document = mock(Document.class);
        when(document.getId()).thenReturn(id);
        return document;
    }

    private DocumentComment comment(long id, Document document, AppUser author) {
        var comment = new DocumentComment();
        comment.setId(id);
        comment.setDocument(document);
        comment.setUser(author);
        return comment;
    }

    private AppUser user(long id, String login, String roleCode) {
        var user = mock(AppUser.class);
        var role = new Role(roleCode, roleCode);
        when(user.getId()).thenReturn(id);
        when(user.getLogin()).thenReturn(login);
        when(user.getFullName()).thenReturn(login);
        when(user.getRole()).thenReturn(role);
        when(user.getEnabled()).thenReturn(true);
        return user;
    }
}
