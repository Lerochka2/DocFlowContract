package by.bsuir.docflow.docflow_backend.accounts.repository;

import by.bsuir.docflow.docflow_backend.accounts.model.UserProfileDetails;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserProfileDetailsRepository extends JpaRepository<UserProfileDetails, Long> {}
