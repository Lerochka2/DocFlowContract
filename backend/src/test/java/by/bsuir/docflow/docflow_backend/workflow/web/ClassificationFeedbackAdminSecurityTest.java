package by.bsuir.docflow.docflow_backend.workflow.web;

import by.bsuir.docflow.docflow_backend.security.SecurityConfig;
import by.bsuir.docflow.docflow_backend.workflow.service.ClassificationFeedbackExportService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** проверяет, что метки обратной связи доступны только администратору. */
@WebMvcTest(ClassificationFeedbackAdminController.class)
@Import(SecurityConfig.class)
@EnableWebSecurity
class ClassificationFeedbackAdminSecurityTest {
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean ClassificationFeedbackExportService service;

    @Test
    void operatorAndAnonymousCannotExportFeedback() throws Exception {
        when(decoder.decode("operator-token")).thenReturn(jwt("operator-token", "DOCUMENT_OPERATOR"));
        mvc.perform(get("/api/admin/classifier-feedback")
                .header("Authorization", "Bearer operator-token"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/classifier-feedback"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void administratorCanExportFeedback() throws Exception {
        when(decoder.decode("admin-token")).thenReturn(jwt("admin-token", "ADMIN"));
        when(service.list(null, 100)).thenReturn(List.of());
        mvc.perform(get("/api/admin/classifier-feedback")
                .header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk());
        verify(service).list(null, 100);
    }

    private Jwt jwt(String token, String role) {
        return Jwt.withTokenValue(token).header("alg", "HS256")
                .subject("security-test").claim("role", role).build();
    }
}
