package by.bsuir.docflow.docflow_backend.workflow.service;

import by.bsuir.docflow.docflow_backend.documents.service.DocumentAccessService;
import by.bsuir.docflow.docflow_backend.workflow.service.ApprovalWorkflowService;
import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.workflow.model.DocumentApprovalStep;
import by.bsuir.docflow.docflow_backend.workflow.model.DocumentRoute;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentVersion;
import by.bsuir.docflow.docflow_backend.accounts.model.Role;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.ApprovalStepStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.RoutingTarget;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.workflow.repository.DocumentApprovalStepRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.workflow.repository.DocumentRouteRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentVersionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** проверяет создание этапа согласования и разграничение доступа по роли. */
class ApprovalWorkflowBehaviorTest {
    private final DocumentApprovalStepRepository steps = mock(DocumentApprovalStepRepository.class);
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final DocumentRouteRepository routes = mock(DocumentRouteRepository.class);
    private final DocumentVersionRepository versions = mock(DocumentVersionRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final DocumentAccessService access = mock(DocumentAccessService.class);
    private final ApprovalWorkflowService service = new ApprovalWorkflowService(
            steps, documents, routes, versions, users, access);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void verifiedDocumentGetsPendingStepForItsRoute() {
        Document document = new Document();
        ReflectionTestUtils.setField(document, "id", 51L);
        document.setStatus(DocumentStatus.VERIFIED);
        StoredFile file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", 61L);
        document.setFile(file);
        DocumentVersion version = new DocumentVersion();
        when(versions.findByDocumentIdAndFileId(51L, 61L)).thenReturn(Optional.of(version));
        when(steps.findByDocumentIdOrderByStepOrderAsc(51L)).thenReturn(List.of());
        DocumentRoute route = new DocumentRoute();
        route.setRoutingTarget(RoutingTarget.LAWYER);
        route.setRoutingReason("Высокий риск");

        service.ensureForRoute(document, route);

        var saved = org.mockito.ArgumentCaptor.forClass(DocumentApprovalStep.class);
        verify(steps).save(saved.capture());
        assertEquals("LAWYER", saved.getValue().getRoleCode());
        assertEquals(ApprovalStepStatus.PENDING, saved.getValue().getStatus());
        assertSame(version, saved.getValue().getDocumentVersion());
        assertEquals("Высокий риск", saved.getValue().getRoutingReason());
    }

    @Test
    void specialistCannotClaimStepAssignedToAnotherRole() {
        AppUser lawyer = new AppUser();
        lawyer.setRole(new Role("LAWYER", "Юрист"));
        when(users.findByLogin("lawyer")).thenReturn(Optional.of(lawyer));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("lawyer", "password", List.of()));
        DocumentApprovalStep step = new DocumentApprovalStep();
        step.setRoleCode("CONTRACT_MANAGER");
        step.setStatus(ApprovalStepStatus.PENDING);
        when(steps.findById(52L)).thenReturn(Optional.of(step));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.claim(52L));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        assertEquals(ApprovalStepStatus.PENDING, step.getStatus());
        verify(steps, never()).save(any());
    }
}
