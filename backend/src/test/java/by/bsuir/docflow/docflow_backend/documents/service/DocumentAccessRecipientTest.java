package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.accounts.model.Role;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.workflow.model.DocumentRoute;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.RoutingTarget;
import by.bsuir.docflow.docflow_backend.workflow.repository.DocumentRouteRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentAccessRecipientTest {
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final DocumentRouteRepository routes = mock(DocumentRouteRepository.class);
    private final DocumentAccessService service = new DocumentAccessService(documents, routes);

    @Test void specialistOnlySeesDocumentWithMatchingCurrentRoute() {
        var document = mock(Document.class);
        when(document.getId()).thenReturn(42L);
        var route = mock(DocumentRoute.class);
        when(route.getRoutingTarget()).thenReturn(RoutingTarget.CONTRACT_MANAGER);
        when(routes.findFirstByDocumentIdOrderByCreatedAtDesc(42L)).thenReturn(Optional.of(route));
        assertFalse(service.canAccess(document, user("LAWYER", true)));
        assertTrue(service.canAccess(document, user("CONTRACT_MANAGER", true)));
    }

    @Test void disabledAdministratorCannotReceiveDocumentLink() {
        var document = mock(Document.class);
        when(document.getId()).thenReturn(42L);
        assertFalse(service.canAccess(document, user("ADMIN", false)));
    }

    private AppUser user(String roleCode, boolean enabled) {
        var user = mock(AppUser.class);
        when(user.getRole()).thenReturn(new Role(roleCode, roleCode));
        when(user.getEnabled()).thenReturn(enabled);
        return user;
    }
}
