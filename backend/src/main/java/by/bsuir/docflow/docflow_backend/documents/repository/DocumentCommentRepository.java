package by.bsuir.docflow.docflow_backend.documents.repository;

import by.bsuir.docflow.docflow_backend.documents.model.DocumentComment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** выполняет запросы к базе данных для комментариев к документам. */
public interface DocumentCommentRepository
        extends JpaRepository<DocumentComment, Long> {

    List<DocumentComment>
    findByDocument_IdOrderByCreatedAtAsc(
            Long documentId
    );
}