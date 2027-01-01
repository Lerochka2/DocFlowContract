package by.bsuir.docflow.docflow_backend.accounts.web;

import by.bsuir.docflow.docflow_backend.accounts.service.ProfileService;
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

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProfileController.class)
@Import(SecurityConfig.class)
@EnableWebSecurity
class ProfileControllerSecurityTest {
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean ProfileService service;

    @Test
    void profileIsPrivateAndUsesAuthenticatedIdentity() throws Exception {
        mvc.perform(get("/api/profile/details")).andExpect(status().isUnauthorized());
        when(decoder.decode("owner-token")).thenReturn(Jwt.withTokenValue("owner-token")
                .header("alg", "HS256").subject("owner")
                .claim("userId", 7).claim("role", "LAWYER").build());
        mvc.perform(put("/api/profile/details").header("Authorization", "Bearer owner-token")
                        .contentType("application/json")
                        .content("{\"phone\":\"123\",\"position\":\"\",\"department\":\"\",\"contactEmail\":\"\",\"photoDataUrl\":\"\"}"))
                .andExpect(status().isOk());
        verify(service).updateDetails(eq(7L), any());
        mvc.perform(patch("/api/profile/reminders/9").header("Authorization", "Bearer owner-token")
                        .contentType("application/json")
                        .content("{\"completed\":true,\"dueDate\":\"2027-01-03\",\"assignee\":\"Иванов\"}"))
                .andExpect(status().isOk());
        verify(service).updateReminder(eq(7L), eq(9L), any());
        mvc.perform(put("/api/profile/details").header("Authorization", "Bearer owner-token")
                        .contentType("application/json")
                        .content("{\"contactEmail\":\"invalid-address\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/profile/reminders/9").header("Authorization", "Bearer owner-token")
                        .contentType("application/json")
                        .content("{\"dueDate\":\"2027-01-03\"}"))
                .andExpect(status().isBadRequest());
    }
}
