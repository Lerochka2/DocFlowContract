package by.bsuir.docflow.docflow_backend.documents.repository;

import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.accounts.model.Role;
import by.bsuir.docflow.docflow_backend.documents.batch.DocumentBatchWorker;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentPageText;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.workflow.model.DocumentRoute;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.RoutingTarget;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:workspace_search;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "spring.flyway.enabled=false",
        "spring.jpa.show-sql=false", "docflow.approval-sla.enabled=false",
        "app.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
})
@Transactional
class DocumentWorkspaceQueryTest {
    @Autowired EntityManager entityManager;
    @Autowired DocumentRepository documents;
    @MockitoBean DocumentBatchWorker batchWorker;

    @Test
    void pagesOnlyAuthorizedMetadataAndCurrentPdfMatches() {
        Role role = new Role("LAWYER", "Lawyer");
        entityManager.persist(role);
        AppUser author = new AppUser();
        author.setLogin("search-test"); author.setPasswordHash("hash");
        author.setFullName("Search Tester"); author.setRole(role);
        entityManager.persist(author);

        Document pdf = document(author, "first.pdf");
        route(pdf, RoutingTarget.LAWYER);
        page(pdf, pdf.getFile().getId(), "поставка оборудования");

        Document stale = document(author, "stale.pdf");
        route(stale, RoutingTarget.LAWYER);
        page(stale, stale.getFile().getId() + 1000, "поставка старой версии");

        Document hidden = document(author, "hidden.pdf");
        route(hidden, RoutingTarget.CONTRACT_MANAGER);
        page(hidden, hidden.getFile().getId(), "поставка скрытого документа");

        Document metadata = document(author, "поставка.pdf");
        route(metadata, RoutingTarget.LAWYER);
        entityManager.flush();
        entityManager.clear();

        var first = documents.searchWorkspace(false, RoutingTarget.LAWYER, null, null, null,
                "поставка", true, LocalDate.now(), LocalDate.now().plusDays(30),
                PageRequest.of(0, 1, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        var second = documents.searchWorkspace(false, RoutingTarget.LAWYER, null, null, null,
                "поставка", true, LocalDate.now(), LocalDate.now().plusDays(30),
                PageRequest.of(1, 1, Sort.by(Sort.Direction.DESC, "createdAt", "id")));

        assertEquals(2, first.getTotalElements());
        assertEquals(metadata.getId(), first.getContent().getFirst().getId());
        assertEquals(pdf.getId(), second.getContent().getFirst().getId());
    }

    private Document document(AppUser author, String name) {
        StoredFile file = new StoredFile();
        file.setOriginalName(name); file.setStoredName(name + System.nanoTime());
        file.setStoragePath("/tmp/" + name); file.setMimeType("application/pdf");
        file.setSizeBytes(10L); file.setSha256Checksum("a".repeat(64));
        entityManager.persist(file);
        Document document = new Document();
        document.setFile(file); document.setCreatedBy(author);
        document.setDocumentType(DocumentType.CONTRACT);
        entityManager.persist(document);
        return document;
    }

    private void route(Document document, RoutingTarget target) {
        DocumentRoute route = new DocumentRoute();
        route.setDocument(document); route.setDocumentType(DocumentType.CONTRACT);
        route.setRoutingTarget(target);
        entityManager.persist(route);
    }

    private void page(Document document, long sourceFileId, String text) {
        DocumentPageText page = new DocumentPageText();
        page.setDocument(document); page.setSourceFileId(sourceFileId);
        page.setPageNumber(1); page.setText(text);
        entityManager.persist(page);
    }
}
