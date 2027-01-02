package by.bsuir.docflow.docflow_backend.workspace.service;

import by.bsuir.docflow.docflow_backend.documents.model.enums.ContractExpirationStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** хранит личные шаблоны PDF-отчётов на сервере. */
@Service
public class WorkspaceReportTemplateService {
    private static final Set<String> ALLOWED_SECTIONS =
            Set.of("overview", "structure", "approvals", "worklist");

    public record ReportFilters(String type, String status, String expirationStatus) {}

    public record ReportTemplate(String name, List<String> sections, ReportFilters filters, Integer activityDays) {
        public ReportTemplate(String name, List<String> sections) {
            this(name, sections, null, null);
        }
    }

    private final JdbcTemplate jdbc;

    public WorkspaceReportTemplateService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** возвращает только шаблоны вошедшего пользователя. */
    public List<ReportTemplate> list(long userId) {
        return jdbc.query(
                "SELECT name, sections, filter_type, filter_status, filter_expiration_status, activity_days "
                        + "FROM dashboard_report_templates WHERE user_id=? ORDER BY name",
                (row, number) -> new ReportTemplate(
                        row.getString("name"),
                        Arrays.asList(row.getString("sections").split(",")),
                        new ReportFilters(row.getString("filter_type"), row.getString("filter_status"),
                                row.getString("filter_expiration_status")),
                        row.getInt("activity_days")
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
        ReportFilters requestedFilters = requested.filters() == null
                ? new ReportFilters("", "", "") : requested.filters();
        ReportFilters filters = new ReportFilters(
                enumFilter(DocumentType.class, requestedFilters.type()),
                enumFilter(DocumentStatus.class, requestedFilters.status()),
                enumFilter(ContractExpirationStatus.class, requestedFilters.expirationStatus()));
        int activityDays = requested.activityDays() == null ? 90 : requested.activityDays();
        if (activityDays != 30 && activityDays != 90 && activityDays != 365) {
            throw invalid();
        }
        String encoded = String.join(",", sections);
        jdbc.update(
                "INSERT INTO dashboard_report_templates "
                        + "(user_id,name,sections,filter_type,filter_status,filter_expiration_status,activity_days) "
                        + "VALUES (?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE sections=?,filter_type=?,filter_status=?,"
                        + "filter_expiration_status=?,activity_days=?,updated_at=CURRENT_TIMESTAMP(6)",
                userId, name, encoded, filters.type(), filters.status(), filters.expirationStatus(), activityDays,
                encoded, filters.type(), filters.status(), filters.expirationStatus(), activityDays
        );
        return new ReportTemplate(name, List.copyOf(sections), filters, activityDays);
    }

    private <T extends Enum<T>> String enumFilter(Class<T> type, String value) {
        if (value == null || value.isBlank()) return "";
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException exception) {
            throw invalid();
        }
    }

    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Недопустимый шаблон отчёта");
    }
}
