package by.bsuir.docflow.docflow_backend.workflow.web;

import by.bsuir.docflow.docflow_backend.workflow.dto.ClassificationFeedbackExportRow;
import by.bsuir.docflow.docflow_backend.workflow.service.ClassificationFeedbackExportService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** отдаёт администратору метки ручной проверки для офлайн-оценки модели. */
@RestController
@RequestMapping("/api/admin/classifier-feedback")
public class ClassificationFeedbackAdminController {
    private final ClassificationFeedbackExportService service;

    public ClassificationFeedbackAdminController(ClassificationFeedbackExportService service) {
        this.service = service;
    }

    @GetMapping
    public List<ClassificationFeedbackExportRow> list(
            @RequestParam(required = false) Long beforeId,
            @RequestParam(defaultValue = "100") int limit) {
        return service.list(beforeId, limit);
    }
}
