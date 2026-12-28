package by.bsuir.docflow.docflow_backend.obligations;

import by.bsuir.docflow.docflow_backend.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** проверяет права на решения по найденным в PDF срокам. */
@WebMvcTest(ObligationController.class)
@Import(SecurityConfig.class)
@EnableWebSecurity
class ObligationControllerSecurityTest {
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean ObligationService service;

    @Test
    void operatorCanConfirmButAnonymousCannot() throws Exception {
        when(decoder.decode("operator-token")).thenReturn(Jwt.withTokenValue("operator-token")
                .header("alg", "HS256").subject("operator")
                .claim("role", "DOCUMENT_OPERATOR").build());
        mvc.perform(post("/api/documents/5/obligations/9/confirm")
                        .header("Authorization", "Bearer operator-token")
                        .contentType("application/json")
                        .content("{\"dueDate\":\"2027-03-15\"}"))
                .andExpect(status().isOk());
        verify(service).confirm(org.mockito.ArgumentMatchers.eq(5L),
                org.mockito.ArgumentMatchers.eq(9L), org.mockito.ArgumentMatchers.any());
        mvc.perform(post("/api/documents/5/obligations/9/reject"))
                .andExpect(status().isUnauthorized());
    }
}
