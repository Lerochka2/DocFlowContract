package by.bsuir.docflow.docflow_backend.obligations;

import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;

/** выбирает предложения и подтверждённые задачи по договору. */
public interface ObligationRepository extends JpaRepository<ContractObligation, Long> {
    List<ContractObligation> findBySourceDocumentIdAndSourceFileIdOrderByIdAsc(Long documentId, Long fileId);
    List<ContractObligation> findByContractDocumentIdOrderByIdDesc(Long contractId);
    List<ContractObligation> findByStatusAndDueDateLessThanEqualOrderByDueDateAsc(
            ObligationStatus status, LocalDate dueDate);
}
