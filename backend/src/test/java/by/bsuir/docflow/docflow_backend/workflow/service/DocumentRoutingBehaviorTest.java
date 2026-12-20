package by.bsuir.docflow.docflow_backend.workflow.service;

import by.bsuir.docflow.docflow_backend.documents.service.DocumentAccessService;
import by.bsuir.docflow.docflow_backend.notifications.service.NotificationService;
import by.bsuir.docflow.docflow_backend.workflow.service.ApprovalWorkflowService;
import by.bsuir.docflow.docflow_backend.workflow.service.DocumentRoutingService;
import by.bsuir.docflow.docflow_backend.intelligence.model.ContractRiskAnalysis;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.workflow.model.DocumentApprovalStep;
import by.bsuir.docflow.docflow_backend.workflow.model.DocumentRoute;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentVersion;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.ApprovalStepStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.RoutingStatus;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.RoutingTarget;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.intelligence.repository.ContractRiskAnalysisRepository;
import by.bsuir.docflow.docflow_backend.workflow.repository.DocumentApprovalStepRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentLinkRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.workflow.repository.DocumentRouteRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentVersionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** проверяет создание, повторный запуск и смену маршрута документа. */
class DocumentRoutingBehaviorTest {
    private final DocumentRouteRepository routes = mock(DocumentRouteRepository.class);
    private final ContractRiskAnalysisRepository risks = mock(ContractRiskAnalysisRepository.class);
    private final DocumentLinkRepository links = mock(DocumentLinkRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final ApprovalWorkflowService approvals = mock(ApprovalWorkflowService.class);
    private DocumentRoutingService service;

    @BeforeEach
    void setUp() {
        service = new DocumentRoutingService(routes, risks, links, users, notifications, approvals);
        when(routes.save(any(DocumentRoute.class))).thenAnswer(call -> call.getArgument(0));
        when(users.findByRoleCodeAndEnabledTrue(anyString())).thenReturn(List.of());
    }

    private Document document(long id, DocumentType type) {
        Document document = new Document();
        ReflectionTestUtils.setField(document, "id", id);
        document.setDocumentType(type);
        return document;
    }

    @Test
    void appendixCreatesRouteToContractManager() {
        Document document = document(41L, DocumentType.APPENDIX);
        document.setStatus(DocumentStatus.LINKED);
        StoredFile file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", 51L);
        document.setFile(file);
        DocumentApprovalStepRepository steps = mock(DocumentApprovalStepRepository.class);
        DocumentVersionRepository versions = mock(DocumentVersionRepository.class);
        when(steps.findByDocumentIdOrderByStepOrderAsc(41L)).thenReturn(List.of());
        when(versions.findByDocumentIdAndFileId(41L, 51L))
                .thenReturn(Optional.of(new DocumentVersion()));
        ApprovalWorkflowService realApprovals = new ApprovalWorkflowService(
                steps, mock(DocumentRepository.class), routes, versions, users,
                mock(DocumentAccessService.class));
        DocumentRoutingService realRouteService = new DocumentRoutingService(
                routes, risks, links, users, notifications, realApprovals);
        when(routes.findFirstByDocumentIdAndRoutingStatusOrderByCreatedAtDesc(41L, RoutingStatus.ROUTED))
                .thenReturn(Optional.empty());

        DocumentRoute route = realRouteService.route(document);

        assertSame(document, route.getDocument());
        assertEquals(RoutingTarget.CONTRACT_MANAGER, route.getRoutingTarget());
        assertEquals(RoutingStatus.ROUTED, route.getRoutingStatus());
        var step = org.mockito.ArgumentCaptor.forClass(DocumentApprovalStep.class);
        verify(steps).save(step.capture());
        assertEquals("CONTRACT_MANAGER", step.getValue().getRoleCode());
        assertEquals(ApprovalStepStatus.PENDING, step.getValue().getStatus());
    }

    @Test
    void unchangedRouteIsReusedWithoutDuplicate() {
        Document document = document(42L, DocumentType.APPENDIX);
        when(routes.findFirstByDocumentIdAndRoutingStatusOrderByCreatedAtDesc(42L, RoutingStatus.ROUTED))
                .thenReturn(Optional.empty());
        DocumentRoute first = service.route(document);
        when(routes.findFirstByDocumentIdAndRoutingStatusOrderByCreatedAtDesc(42L, RoutingStatus.ROUTED))
                .thenReturn(Optional.of(first));

        DocumentRoute second = service.route(document);

        assertSame(first, second);
        verify(routes, times(1)).save(any(DocumentRoute.class));
        verify(approvals, times(2)).ensureForRoute(document, first);
    }

    @Test
    void highRiskCancelsManagerRouteAndCreatesLawyerRoute() {
        Document document = document(43L, DocumentType.CONTRACT);
        StoredFile file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", 53L);
        document.setFile(file);
        ContractRiskAnalysis analysis = new ContractRiskAnalysis();
        analysis.setSourceFileId(53L);
        analysis.setRiskLevel("HIGH");
        analysis.setRiskScore(75);
        when(risks.findFirstByDocumentIdAndSourceFileIdOrderByAnalyzedAtDescIdDesc(43L, 53L))
                .thenReturn(Optional.empty(), Optional.of(analysis));
        when(routes.findFirstByDocumentIdAndRoutingStatusOrderByCreatedAtDesc(43L, RoutingStatus.ROUTED))
                .thenReturn(Optional.empty());
        DocumentRoute oldRoute = service.route(document);
        when(routes.findFirstByDocumentIdAndRoutingStatusOrderByCreatedAtDesc(43L, RoutingStatus.ROUTED))
                .thenReturn(Optional.of(oldRoute));

        DocumentRoute newRoute = service.route(document);

        assertEquals(RoutingTarget.CONTRACT_MANAGER, oldRoute.getRoutingTarget());
        assertEquals(RoutingStatus.CANCELLED, oldRoute.getRoutingStatus());
        assertNotSame(oldRoute, newRoute);
        assertEquals(RoutingTarget.LAWYER, newRoute.getRoutingTarget());
        assertEquals(RoutingStatus.ROUTED, newRoute.getRoutingStatus());
        verify(approvals).ensureForRoute(document, newRoute);
    }

    @Test
    void ignoresRiskAnalysisOfPreviousPdfVersion() {
        Document document = document(44L, DocumentType.CONTRACT);
        StoredFile currentFile = new StoredFile();
        ReflectionTestUtils.setField(currentFile, "id", 54L);
        document.setFile(currentFile);
        ContractRiskAnalysis previousAnalysis = new ContractRiskAnalysis();
        previousAnalysis.setSourceFileId(53L);
        previousAnalysis.setRiskLevel("HIGH");
        previousAnalysis.setRiskScore(75);
        when(risks.findFirstByDocumentIdAndSourceFileIdOrderByAnalyzedAtDescIdDesc(44L, 54L))
                .thenReturn(Optional.of(previousAnalysis));

        DocumentRoute route = service.route(document);

        assertEquals(RoutingTarget.CONTRACT_MANAGER, route.getRoutingTarget());
    }

    @Test
    void retainsLawyerReviewForHighRiskLegacyAnalysisWithoutKnownVersion() {
        Document document = document(45L, DocumentType.CONTRACT);
        StoredFile currentFile = new StoredFile();
        ReflectionTestUtils.setField(currentFile, "id", 55L);
        document.setFile(currentFile);
        ContractRiskAnalysis legacyAnalysis = new ContractRiskAnalysis();
        legacyAnalysis.setRiskLevel("HIGH");
        legacyAnalysis.setRiskScore(75);
        when(risks.findFirstByDocumentIdAndSourceFileIdIsNullOrderByAnalyzedAtDescIdDesc(45L))
                .thenReturn(Optional.of(legacyAnalysis));

        DocumentRoute route = service.route(document);

        assertEquals(RoutingTarget.LAWYER, route.getRoutingTarget());
        assertTrue(route.getRoutingReason().contains("текущей версии"));
    }
}
