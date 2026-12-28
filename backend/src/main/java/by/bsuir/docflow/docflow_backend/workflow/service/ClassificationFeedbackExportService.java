package by.bsuir.docflow.docflow_backend.workflow.service;

import by.bsuir.docflow.docflow_backend.workflow.dto.ClassificationFeedbackExportRow;
import by.bsuir.docflow.docflow_backend.workflow.model.ClassificationFeedback;
import by.bsuir.docflow.docflow_backend.workflow.repository.ClassificationFeedbackRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** предоставляет ограниченный список ручных решений для контролируемой подготовки датасета. */
@Service
public class ClassificationFeedbackExportService {
    private final ClassificationFeedbackRepository repository;

    public ClassificationFeedbackExportService(ClassificationFeedbackRepository repository) {
        this.repository = repository;
    }

    /** читает страницу решений, исключая распознанный текст и личность проверяющего. */
    @Transactional(readOnly = true)
    public List<ClassificationFeedbackExportRow> list(Long beforeId, int limit) {
        if (limit < 1 || limit > 200 || (beforeId != null && beforeId < 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректные параметры страницы");
        }
        var page = PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "id"));
        List<ClassificationFeedback> feedback = beforeId == null
                ? repository.findAll(page).getContent()
                : repository.findByIdLessThanOrderByIdDesc(beforeId, page);
        return feedback.stream().map(this::toRow).toList();
    }

    private ClassificationFeedbackExportRow toRow(ClassificationFeedback feedback) {
        var predicted = feedback.getPredictedType();
        var selected = feedback.getFinalType();
        return new ClassificationFeedbackExportRow(
                feedback.getId(), feedback.getDocumentId(), feedback.getSourceFileId(),
                feedback.getAiResultId(), predicted == null ? null : predicted.name(),
                selected.name(), predicted == null || predicted != selected,
                feedback.getModelVersion(), feedback.getConfidence(), feedback.getCreatedAt());
    }
}
