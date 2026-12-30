package by.bsuir.docflow.docflow_backend.documents.web;

import by.bsuir.docflow.docflow_backend.documents.service.DocumentChangeProposalService;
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

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** проверяет, что решения по правкам доступны только специалистам и администратору. */
@WebMvcTest(DocumentChangeProposalController.class)
@Import(SecurityConfig.class)
@EnableWebSecurity
class DocumentChangeProposalControllerSecurityTest {
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean DocumentChangeProposalService service;

    @Test void operatorCanCreateButCannotDecide() throws Exception {
        when(decoder.decode("operator-token")).thenReturn(token("operator-token", "DOCUMENT_OPERATOR"));
        mvc.perform(post("/api/documents/42/change-proposals")
                        .header("Authorization", "Bearer operator-token")
                        .contentType("application/json")
                        .content("{\"versionId\":11,\"pageNumber\":1,\"originalText\":\"было\",\"proposedText\":\"стало\",\"reason\":\"причина\"}"))
                .andExpect(status().isCreated());
        verify(service).create(eq(42L), any());

        mvc.perform(post("/api/documents/42/change-proposals/9/decision")
                        .header("Authorization", "Bearer operator-token")
                        .contentType("application/json")
                        .content("{\"decision\":\"ACCEPTED\"}"))
                .andExpect(status().isForbidden());
        verify(service, org.mockito.Mockito.never()).decide(anyLong(), anyLong(), any());
    }

    @Test void lawyerCanDecideAndAnonymousCannotRead() throws Exception {
        when(decoder.decode("lawyer-token")).thenReturn(token("lawyer-token", "LAWYER"));
        mvc.perform(post("/api/documents/42/change-proposals/9/decision")
                        .header("Authorization", "Bearer lawyer-token")
                        .contentType("application/json")
                        .content("{\"decision\":\"ACCEPTED\"}"))
                .andExpect(status().isOk());
        verify(service).decide(eq(42L), eq(9L), any());

        mvc.perform(get("/api/documents/42/change-proposals"))
                .andExpect(status().isUnauthorized());
    }

    private Jwt token(String value, String role) {
        return Jwt.withTokenValue(value).header("alg", "HS256")
                .subject(role.toLowerCase()).claim("role", role).build();
    }
}
