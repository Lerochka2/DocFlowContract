package by.bsuir.docflow.docflow_backend.workspace.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class WorkspaceReportTemplateServiceTest {
    @Test
    void rejectsUnknownSectionBeforeWritingToDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        WorkspaceReportTemplateService service = new WorkspaceReportTemplateService(jdbc);

        ResponseStatusException failure = assertThrows(ResponseStatusException.class,
                () -> service.save(17L, new WorkspaceReportTemplateService.ReportTemplate(
                        "Мой отчёт", List.of("overview", "secret")
                )));

        assertEquals(400, failure.getStatusCode().value());
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsRepeatedSectionsBeforeWritingToDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        WorkspaceReportTemplateService service = new WorkspaceReportTemplateService(jdbc);

        assertThrows(ResponseStatusException.class,
                () -> service.save(17L, new WorkspaceReportTemplateService.ReportTemplate(
                        "Мой отчёт", List.of("overview", "overview")
                )));

        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsUnknownSavedFilterAndPeriodBeforeWritingToDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        WorkspaceReportTemplateService service = new WorkspaceReportTemplateService(jdbc);

        assertThrows(ResponseStatusException.class,
                () -> service.save(17L, new WorkspaceReportTemplateService.ReportTemplate(
                        "Мой отчёт", List.of("overview"),
                        new WorkspaceReportTemplateService.ReportFilters("INVOICE", "", ""), 90)));
        assertThrows(ResponseStatusException.class,
                () -> service.save(17L, new WorkspaceReportTemplateService.ReportTemplate(
                        "Мой отчёт", List.of("overview"),
                        new WorkspaceReportTemplateService.ReportFilters("CONTRACT", "", ""), 500)));
        verifyNoInteractions(jdbc);
    }
}
