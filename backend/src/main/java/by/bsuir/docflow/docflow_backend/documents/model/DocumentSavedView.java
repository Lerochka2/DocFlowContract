package by.bsuir.docflow.docflow_backend.documents.model;

import jakarta.persistence.*;

/** A named document filter owned by one user. */
@Entity
@Table(name = "document_saved_views")
public class DocumentSavedView {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(name = "search_query", length = 120)
    private String query;

    @Column(name = "document_type", length = 50)
    private String type;

    @Column(name = "document_status", length = 50)
    private String status;

    @Column(name = "expiration_status", length = 50)
    private String expirationStatus;

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getQuery() { return query; }
    public void setQuery(String query) { this.query = query; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getExpirationStatus() { return expirationStatus; }
    public void setExpirationStatus(String expirationStatus) { this.expirationStatus = expirationStatus; }
}
