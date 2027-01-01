package by.bsuir.docflow.docflow_backend.accounts.model;

import jakarta.persistence.*;

@Entity
@Table(name = "user_profile_details")
public class UserProfileDetails {
    @Id
    @Column(name = "user_id")
    private Long userId;
    @Column(length = 40)
    private String phone;
    @Column(length = 255)
    private String position;
    @Column(length = 255)
    private String department;
    @Column(name = "contact_email", length = 255)
    private String contactEmail;
    @Column(name = "photo_content_type", length = 32)
    private String photoContentType;
    @Lob
    @Column(name = "photo_bytes", columnDefinition = "MEDIUMBLOB")
    private byte[] photoBytes;

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getPosition() { return position; }
    public void setPosition(String position) { this.position = position; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }
    public String getPhotoContentType() { return photoContentType; }
    public void setPhotoContentType(String photoContentType) { this.photoContentType = photoContentType; }
    public byte[] getPhotoBytes() { return photoBytes; }
    public void setPhotoBytes(byte[] photoBytes) { this.photoBytes = photoBytes; }
}
