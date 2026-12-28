package by.bsuir.docflow.docflow_backend.documents.repository;

import by.bsuir.docflow.docflow_backend.documents.model.DocumentPageText;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/** выбирает текст страниц текущих PDF и обновляет его после анализа. */
public interface DocumentPageTextRepository extends JpaRepository<DocumentPageText, Long> {
    List<DocumentPageText> findByDocumentIdAndSourceFileIdOrderByPageNumber(Long documentId, Long sourceFileId);

    @Modifying
    @Query("delete from DocumentPageText p where p.document.id = :documentId and p.sourceFileId = :sourceFileId")
    void deleteByDocumentIdAndSourceFileId(@Param("documentId") Long documentId,
                                           @Param("sourceFileId") Long sourceFileId);

    @Query(value = """
            SELECT p.* FROM document_page_texts p
            JOIN documents d ON d.id = p.document_id AND d.file_id = p.source_file_id
            WHERE p.document_id IN (:documentIds)
              AND LOCATE(CONVERT(:query USING utf8mb4) COLLATE utf8mb4_bin,
                         LOWER(p.page_text) COLLATE utf8mb4_bin) > 0
              AND p.page_number = (
                  SELECT MIN(p2.page_number) FROM document_page_texts p2
                  WHERE p2.document_id = p.document_id
                    AND p2.source_file_id = p.source_file_id
                    AND LOCATE(CONVERT(:query USING utf8mb4) COLLATE utf8mb4_bin,
                               LOWER(p2.page_text) COLLATE utf8mb4_bin) > 0
              )
            """, nativeQuery = true)
    List<DocumentPageText> findFirstMatchesForCurrentFiles(@Param("documentIds") List<Long> documentIds,
                                                           @Param("query") String query);
}
