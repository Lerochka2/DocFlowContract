package by.bsuir.docflow.docflow_backend.workspace.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** хранит личные шаблоны PDF-отчётов на сервере. */
@Service
public class WorkspaceReportTemplateService {
    private static final Set<String> ALLOWED_SECTIONS =
            Set.of("overview", "structure", "approvals", "worklist");

    public record ReportTemplate(String name, List<String> sections) {}

    private final JdbcTemplate jdbc;

    public WorkspaceReportTemplateService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** возвращает только шаблоны вошедшего пользователя. */
    public List<ReportTemplate> list(long userId) {
        return jdbc.query(
                "SELECT name, sections FROM dashboard_report_templates WHERE user_id=? ORDER BY name",
                (row, number) -> new ReportTemplate(
                        row.getString("name"),
                        Arrays.asList(row.getString("sections").split(","))
                ),
                userId
        );
    }

    /** создаёт или заменяет шаблон без изменения чужих записей. */
    public ReportTemplate save(long userId, ReportTemplate requested) {
        if (requested == null || requested.name() == null || requested.sections() == null) {
            throw invalid();
        }
        String name = requested.name().trim();
        if (name.isEmpty() || name.length() > 60 || requested.sections().isEmpty()
                || requested.sections().size() > ALLOWED_SECTIONS.size()) {
            throw invalid();
        }
        List<String> sections = new ArrayList<>(requested.sections());
        if (sections.stream().anyMatch(section -> section == null || !ALLOWED_SECTIONS.contains(section))
                || Set.copyOf(sections).size() != sections.size()) {
            throw invalid();
        }
        String encoded = String.join(",", sections);
        jdbc.update(
                "INSERT INTO dashboard_report_templates (user_id,name,sections) VALUES (?,?,?) "
                        + "ON DUPLICATE KEY UPDATE sections=?,updated_at=CURRENT_TIMESTAMP(6)",
                userId, name, encoded, encoded
        );
        return new ReportTemplate(name, List.copyOf(sections));
    }

    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Недопустимый шаблон отчёта");
    }
}
