package by.bsuir.docflow.docflow_backend.notifications.web;

import by.bsuir.docflow.docflow_backend.notifications.dto.NotificationResponse;
import by.bsuir.docflow.docflow_backend.notifications.service.NotificationService;
import by.bsuir.docflow.docflow_backend.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(NotificationController.class)
@Import(SecurityConfig.class)
@EnableWebSecurity
class NotificationControllerPageTest {
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean NotificationService service;

    @Test void authenticatedRequestGetsBoundedPageEnvelope() throws Exception {
        when(decoder.decode("user-token")).thenReturn(Jwt.withTokenValue("user-token")
                .header("alg", "HS256").subject("lawyer").claim("role", "LAWYER").build());
        var item = new NotificationResponse();
        item.setId(9L);
        item.setType("DOCUMENT_COMMENT_MENTION");
        item.setTitle("Mention");
        when(service.getCurrentUserNotifications(1, 20)).thenReturn(
                new PageImpl<>(List.of(item), PageRequest.of(1, 20), 21));

        mvc.perform(get("/api/notifications?page=1&size=20")
                        .header("Authorization", "Bearer user-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(9))
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.pageable").doesNotExist());
        verify(service).getCurrentUserNotifications(1, 20);
    }

    @Test void anonymousCannotListNotifications() throws Exception {
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }
}
