package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.dto.DocumentSavedViewRequest;
import by.bsuir.docflow.docflow_backend.documents.dto.DocumentSavedViewResponse;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentSavedView;
import by.bsuir.docflow.docflow_backend.documents.model.enums.ContractExpirationStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentSavedViewRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;

@Service
public class DocumentSavedViewService {
    private final DocumentSavedViewRepository repository;

    public DocumentSavedViewService(DocumentSavedViewRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<DocumentSavedViewResponse> list(Long userId) {
        return repository.findByUserIdOrderByNameAscIdAsc(userId).stream().map(this::toResponse).toList();
    }

    @Transactional
    public DocumentSavedViewResponse create(Long userId, DocumentSavedViewRequest request) {
        if (request == null) throw badRequest("Нужны параметры фильтра");
        String name = optional(request.name());
        String query = optional(request.query());
        if (name == null || name.length() > 80 || (query != null && query.length() > 120)) {
            throw badRequest("Название должно содержать 1–80 символов, запрос — не более 120");
        }
        String type = enumName(request.type(), DocumentType.class);
        String status = enumName(request.status(), DocumentStatus.class);
        String expiration = enumName(request.expirationStatus(), ContractExpirationStatus.class);
        DocumentSavedView view = new DocumentSavedView();
        view.setUserId(userId);
        view.setName(name);
        view.setQuery(query);
        view.setType(type);
        view.setStatus(status);
        view.setExpirationStatus(expiration);
        return toResponse(repository.save(view));
    }

    @Transactional
    public void delete(Long userId, Long viewId) {
        DocumentSavedView view = repository.findByIdAndUserId(viewId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Фильтр не найден"));
        repository.delete(view);
    }

    private <T extends Enum<T>> String enumName(String value, Class<T> type) {
        String normalized = optional(value);
        if (normalized == null) return null;
        try {
            return Enum.valueOf(type, normalized.toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException ignored) {
            throw badRequest("Неизвестное значение фильтра: " + normalized);
        }
    }

    private String optional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private DocumentSavedViewResponse toResponse(DocumentSavedView view) {
        return new DocumentSavedViewResponse(view.getId(), view.getName(), view.getQuery(),
                view.getType(), view.getStatus(), view.getExpirationStatus());
    }
}
