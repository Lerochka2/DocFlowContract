package by.bsuir.docflow.docflow_backend.accounts.repository;

import by.bsuir.docflow.docflow_backend.accounts.model.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/** выполняет запросы к базе данных для ролей пользователей. */
public interface RoleRepository extends JpaRepository<Role, Long> {

    Optional<Role> findByCode(String code);
}