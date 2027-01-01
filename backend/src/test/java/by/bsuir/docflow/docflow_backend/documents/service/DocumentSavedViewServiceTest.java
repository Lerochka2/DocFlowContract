package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.dto.DocumentSavedViewRequest;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentSavedView;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentSavedViewRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DocumentSavedViewServiceTest {
    @Test
    void savesNormalizedFiltersForCurrentUser() {
        var repository = mock(DocumentSavedViewRepository.class);
        when(repository.save(any(DocumentSavedView.class))).thenAnswer(call -> call.getArgument(0));
        var service = new DocumentSavedViewService(repository);

        var saved = service.create(12L,
                new DocumentSavedViewRequest("  Срочные  ", "  поставка  ", "CONTRACT", "VERIFIED", "EXPIRED"));

        assertEquals("Срочные", saved.name());
        assertEquals("поставка", saved.query());
        verify(repository).save(argThat(view -> view.getUserId().equals(12L)
                && view.getName().equals("Срочные")));
    }

    @Test
    void neverDeletesAnotherUsersView() {
        var repository = mock(DocumentSavedViewRepository.class);
        when(repository.findByIdAndUserId(7L, 12L)).thenReturn(Optional.empty());
        var service = new DocumentSavedViewService(repository);

        assertThrows(ResponseStatusException.class, () -> service.delete(12L, 7L));
        verify(repository, never()).delete(any(DocumentSavedView.class));
    }

    @Test
    void rejectsInvalidFilterBeforePersistence() {
        var repository = mock(DocumentSavedViewRepository.class);
        var service = new DocumentSavedViewService(repository);

        assertThrows(ResponseStatusException.class, () -> service.create(12L,
                new DocumentSavedViewRequest("Review", null, "UNKNOWN", null, null)));
        verify(repository, never()).save(any(DocumentSavedView.class));
    }
}
