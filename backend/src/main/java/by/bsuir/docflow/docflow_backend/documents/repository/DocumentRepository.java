package by.bsuir.docflow.docflow_backend.documents.repository;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.RoutingTarget;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.time.LocalDate;

/** выполняет запросы к базе данных для документов. */
public interface DocumentRepository
        extends JpaRepository<Document, Long> {

    String WORKSPACE_FILTER = """
            from Document d join d.file f
            where (:allDocuments = true or exists (
                select r.id from DocumentRoute r where r.document = d
                  and r.routingTarget = :routingTarget
                  and not exists (
                    select newer.id from DocumentRoute newer where newer.document = d
                      and (newer.createdAt > r.createdAt
                        or (newer.createdAt = r.createdAt and newer.id > r.id))
                  )
            ))
              and (:documentType is null or d.documentType = :documentType)
              and (:documentStatus is null or d.status = :documentStatus)
              and (:expirationStatus is null or (
                d.documentType = by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType.CONTRACT
                and ((:expirationStatus = 'NOT_SPECIFIED' and d.validTo is null)
                  or (:expirationStatus = 'EXPIRED' and d.validTo < :today)
                  or (:expirationStatus = 'EXPIRING_SOON' and d.validTo between :today and :soonDate)
                  or (:expirationStatus = 'ACTIVE' and d.validTo > :soonDate))
              ))
              and (:query is null
                or locate(:query, lower(coalesce(f.originalName, ''))) > 0
                or locate(:query, lower(coalesce(d.documentNumber, ''))) > 0
                or locate(:query, lower(coalesce(d.subject, ''))) > 0
                or (:searchPdf = true and exists (
                    select p.id from DocumentPageText p where p.document = d
                      and p.sourceFileId = f.id
                      and locate(:query, lower(p.text)) > 0
                )))
            """;

    @Query(value = "select d " + WORKSPACE_FILTER,
            countQuery = "select count(d.id) " + WORKSPACE_FILTER)
    Page<Document> searchWorkspace(
            @Param("allDocuments") boolean allDocuments,
            @Param("routingTarget") RoutingTarget routingTarget,
            @Param("documentType") DocumentType documentType,
            @Param("documentStatus") DocumentStatus documentStatus,
            @Param("expirationStatus") String expirationStatus,
            @Param("query") String query,
            @Param("searchPdf") boolean searchPdf,
            @Param("today") LocalDate today,
            @Param("soonDate") LocalDate soonDate,
            Pageable pageable);

    List<Document>
    findAllByOrderByCreatedAtDesc();

    Optional<Document>
    findByFileId(
            Long fileId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Document d where d.id = :id")
    Optional<Document> findByIdForUpdate(@Param("id") Long id);

    @Query("select d from Document d join fetch d.file where d.id = :id")
    Optional<Document> findWithFileById(@Param("id") Long id);
}
