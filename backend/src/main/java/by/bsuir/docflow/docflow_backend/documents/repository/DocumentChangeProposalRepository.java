package by.bsuir.docflow.docflow_backend.documents.repository;

import by.bsuir.docflow.docflow_backend.documents.model.DocumentChangeProposal;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** получает предложенные правки документа в порядке создания. */
public interface DocumentChangeProposalRepository extends JpaRepository<DocumentChangeProposal, Long> {
    List<DocumentChangeProposal> findByDocument_IdOrderByCreatedAtAscIdAsc(Long documentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from DocumentChangeProposal p where p.id = :id")
    Optional<DocumentChangeProposal> findByIdForUpdate(@Param("id") Long id);
}
