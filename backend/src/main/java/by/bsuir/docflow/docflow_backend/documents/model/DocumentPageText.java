package by.bsuir.docflow.docflow_backend.documents.model;

import jakarta.persistence.*;

/** хранит извлечённый текст конкретной страницы определённой версии PDF. */
@Entity
@Table(name = "document_page_texts")
public class DocumentPageText {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false)
    private Document document;

    @Column(name = "source_file_id", nullable = false)
    private Long sourceFileId;

    @Column(name = "page_number", nullable = false)
    private Integer pageNumber;

    @Column(name = "page_text", nullable = false, columnDefinition = "LONGTEXT")
    private String text;

    public Long getId() { return id; }
    public Document getDocument() { return document; }
    public void setDocument(Document document) { this.document = document; }
    public Long getSourceFileId() { return sourceFileId; }
    public void setSourceFileId(Long sourceFileId) { this.sourceFileId = sourceFileId; }
    public Integer getPageNumber() { return pageNumber; }
    public void setPageNumber(Integer pageNumber) { this.pageNumber = pageNumber; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
}
