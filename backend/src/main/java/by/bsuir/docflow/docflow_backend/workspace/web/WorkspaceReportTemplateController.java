package by.bsuir.docflow.docflow_backend.workspace.web;

import by.bsuir.docflow.docflow_backend.workspace.service.WorkspaceReportTemplateService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** выдаёт и сохраняет личные шаблоны дашборд-отчётов. */
@RestController
@RequestMapping("/api/workspace/report-templates")
public class WorkspaceReportTemplateController {
    private final WorkspaceReportTemplateService templates;

    public WorkspaceReportTemplateController(WorkspaceReportTemplateService templates) {
        this.templates = templates;
    }

    @GetMapping
    public List<WorkspaceReportTemplateService.ReportTemplate> list(@AuthenticationPrincipal Jwt jwt) {
        return templates.list(owner(jwt));
    }

    @PostMapping
    public WorkspaceReportTemplateService.ReportTemplate save(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody WorkspaceReportTemplateService.ReportTemplate requested
    ) {
        return templates.save(owner(jwt), requested);
    }

    private long owner(Jwt jwt) {
        Number id = jwt.getClaim("userId");
        if (id == null) throw new IllegalStateException("JWT не содержит идентификатор пользователя");
        return id.longValue();
    }
}
