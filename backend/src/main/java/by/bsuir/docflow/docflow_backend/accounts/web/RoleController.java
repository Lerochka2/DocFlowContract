package by.bsuir.docflow.docflow_backend.accounts.web;

import by.bsuir.docflow.docflow_backend.accounts.model.Role;
import by.bsuir.docflow.docflow_backend.accounts.repository.RoleRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** отдаёт доступные роли системы. */
@RestController
@RequestMapping("/api/roles")
public class RoleController {

    private final RoleRepository roleRepository;

    public RoleController(RoleRepository roleRepository) {
        this.roleRepository = roleRepository;
    }

    @GetMapping
    public List<Role> getRoles() {
        return roleRepository.findAll();
    }
}