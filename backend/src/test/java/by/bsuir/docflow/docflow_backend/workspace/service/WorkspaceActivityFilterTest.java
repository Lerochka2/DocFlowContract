package by.bsuir.docflow.docflow_backend.workspace.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.service.ContractExpirationService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentAccessService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementSetter;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.PreparedStatement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WorkspaceActivityFilterTest {
    @Test
    void excludedDocumentsCannotContributeAuditActivity() {
        var documents = mock(DocumentRepository.class);
        var access = mock(DocumentAccessService.class);
        var jdbc = mock(JdbcTemplate.class);
        var service = new WorkspaceActivityService(documents, access, jdbc,
                new ContractExpirationService());
        var document = new Document();
        ReflectionTestUtils.setField(document, "id", 42L);
        document.setStatus(DocumentStatus.UPLOADED);
        when(documents.findAll()).thenReturn(List.of(document));
        when(access.filterAccessibleDocuments(anyList())).thenAnswer(call -> call.getArgument(0));

        var result = service.getActivity(30, null, "SENT_TO_SED", null);

        assertEquals(0, result.last30Days());
        assertEquals(0, result.maxDailyDocuments());
        verifyNoInteractions(jdbc);
    }

    @Test
    void auditQueriesReceiveOnlyDocumentIdsInTheSelectedScope() throws Exception {
        var documents = mock(DocumentRepository.class);
        var access = mock(DocumentAccessService.class);
        var jdbc = mock(JdbcTemplate.class);
        var service = new WorkspaceActivityService(documents, access, jdbc,
                new ContractExpirationService());
        var selected = new Document();
        ReflectionTestUtils.setField(selected, "id", 42L);
        selected.setStatus(DocumentStatus.VERIFIED);
        var excluded = new Document();
        ReflectionTestUtils.setField(excluded, "id", 43L);
        excluded.setStatus(DocumentStatus.UPLOADED);
        when(documents.findAll()).thenReturn(List.of(selected, excluded));
        when(access.filterAccessibleDocuments(anyList())).thenAnswer(call -> call.getArgument(0));

        service.getActivity(30, null, "VERIFIED", null);

        var setter = ArgumentCaptor.forClass(PreparedStatementSetter.class);
        verify(jdbc, times(2)).query(anyString(), setter.capture(), any(RowCallbackHandler.class));
        var prepared = mock(PreparedStatement.class);
        setter.getAllValues().get(0).setValues(prepared);
        verify(prepared).setLong(3, 42L);
        verify(prepared, times(0)).setLong(4, 43L);
    }
}
