package by.bsuir.docflow.docflow_backend.obligations;

import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** хранит срок, источник в PDF и историю решения специалиста. */
@Entity
@Table(name = "contract_obligations")
public class ContractObligation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "contract_document_id", nullable = false)
    private Document contractDocument;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_document_id", nullable = false)
    private Document sourceDocument;
    @Column(name = "source_file_id", nullable = false)
    private Long sourceFileId;
    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 30)
    private ObligationKind kind;
    @Column(name = "due_date")
    private LocalDate dueDate;
    @Column(name = "page_number", nullable = false)
    private Integer pageNumber;
    @Column(name = "excerpt", nullable = false, length = 500)
    private String excerpt;
    @Column(name = "evidence_hash", nullable = false, length = 64)
    private String evidenceHash;
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private ObligationStatus status = ObligationStatus.PROPOSED;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supersedes_id")
    private ContractObligation supersedes;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private AppUser reviewedBy;
    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;
    @Column(name = "completed_at")
    private LocalDateTime completedAt;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist void onCreate() { if (createdAt == null) createdAt = LocalDateTime.now(); }
    public Long getId() { return id; }
    public Document getContractDocument() { return contractDocument; }
    public void setContractDocument(Document value) { contractDocument = value; }
    public Document getSourceDocument() { return sourceDocument; }
    public void setSourceDocument(Document value) { sourceDocument = value; }
    public Long getSourceFileId() { return sourceFileId; }
    public void setSourceFileId(Long value) { sourceFileId = value; }
    public ObligationKind getKind() { return kind; }
    public void setKind(ObligationKind value) { kind = value; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate value) { dueDate = value; }
    public Integer getPageNumber() { return pageNumber; }
    public void setPageNumber(Integer value) { pageNumber = value; }
    public String getExcerpt() { return excerpt; }
    public void setExcerpt(String value) { excerpt = value; }
    public String getEvidenceHash() { return evidenceHash; }
    public void setEvidenceHash(String value) { evidenceHash = value; }
    public ObligationStatus getStatus() { return status; }
    public void setStatus(ObligationStatus value) { status = value; }
    public ContractObligation getSupersedes() { return supersedes; }
    public void setSupersedes(ContractObligation value) { supersedes = value; }
    public AppUser getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(AppUser value) { reviewedBy = value; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime value) { reviewedAt = value; }
    public LocalDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(LocalDateTime value) { completedAt = value; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
