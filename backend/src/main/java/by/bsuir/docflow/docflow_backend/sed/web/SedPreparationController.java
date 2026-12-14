package by.bsuir.docflow.docflow_backend.sed.web;

import by.bsuir.docflow.docflow_backend.sed.dto.SedPreparationResponse;
import by.bsuir.docflow.docflow_backend.sed.service.SedPreparationService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** проверяет и подготавливает документ к отправке в СЭД. */
@RestController
@RequestMapping("/api/documents")
public class SedPreparationController {

    private final SedPreparationService sedPreparationService;

    public SedPreparationController(
            SedPreparationService sedPreparationService
    ) {
        this.sedPreparationService =
                sedPreparationService;
    }

    @PostMapping("/{documentId}/prepare-for-sed")
    public SedPreparationResponse prepareForSed(
            @PathVariable Long documentId
    ) {
        return sedPreparationService
                .prepare(documentId);
    }
}