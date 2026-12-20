package by.bsuir.docflow.docflow_backend.intelligence.repository;

import by.bsuir.docflow.docflow_backend.intelligence.model.ContractRiskAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/** выполняет запросы к базе данных для анализов рисков договоров. */
public interface ContractRiskAnalysisRepository
        extends JpaRepository<ContractRiskAnalysis, Long> {

    Optional<ContractRiskAnalysis>
    findFirstByDocumentIdAndSourceFileIdOrderByAnalyzedAtDescIdDesc(
            Long documentId,
            Long sourceFileId
    );

    Optional<ContractRiskAnalysis>
    findFirstByDocumentIdAndSourceFileIdIsNullOrderByAnalyzedAtDescIdDesc(
            Long documentId
    );
}
