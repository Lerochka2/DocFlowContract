package by.bsuir.docflow.docflow_backend.accounts.service;

import by.bsuir.docflow.docflow_backend.accounts.dto.profile.CreateReminderRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.profile.UpdateReminderRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.profile.ProfileDetailsRequest;
import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.accounts.model.UserReminder;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.accounts.repository.UserReminderRepository;
import by.bsuir.docflow.docflow_backend.accounts.repository.UserProfileDetailsRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ProfilePersistenceTest {
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final UserReminderRepository reminders = mock(UserReminderRepository.class);
    private final UserProfileDetailsRepository details = mock(UserProfileDetailsRepository.class);
    private final ProfileService service = new ProfileService(users, reminders, details);

    @Test
    void createsAndUpdatesPersistentReminderFields() {
        AppUser owner = new AppUser();
        owner.setEnabled(true);
        when(users.findById(1L)).thenReturn(Optional.of(owner));
        when(reminders.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var created = service.createReminder(1L,
                new CreateReminderRequest(" Review ", LocalDate.of(2027, 1, 3), "Иванов"));
        assertEquals("Review", created.text());
        assertEquals(LocalDate.of(2027, 1, 3), created.dueDate());
        assertEquals("Иванов", created.assignee());
        assertFalse(created.completed());

        UserReminder stored = new UserReminder();
        AppUser storedOwner = mock(AppUser.class);
        when(storedOwner.getId()).thenReturn(1L);
        stored.setUser(storedOwner);
        when(reminders.findById(7L)).thenReturn(Optional.of(stored));
        var updated = service.updateReminder(1L, 7L,
                new UpdateReminderRequest(true, LocalDate.of(2027, 1, 4), "Петров"));
        assertTrue(updated.completed());
        assertEquals(LocalDate.of(2027, 1, 4), updated.dueDate());
        assertEquals("Петров", updated.assignee());
    }

    @Test
    void cannotUpdateAnotherUsersReminder() {
        AppUser current = new AppUser();
        current.setEnabled(true);
        when(users.findById(1L)).thenReturn(Optional.of(current));
        UserReminder stored = new UserReminder();
        AppUser owner = mock(AppUser.class);
        when(owner.getId()).thenReturn(2L);
        stored.setUser(owner);
        when(reminders.findById(7L)).thenReturn(Optional.of(stored));
        assertThrows(ResponseStatusException.class,
                () -> service.updateReminder(1L, 7L,
                        new UpdateReminderRequest(true, null, null)));
        verify(reminders, never()).save(any());
    }

    @Test
    void profileDetailsRoundTripAndRejectsDisguisedImage() {
        AppUser current = new AppUser();
        current.setEnabled(true);
        when(users.findById(1L)).thenReturn(Optional.of(current));
        when(details.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        byte[] pngSignature = {(byte)137, 80, 78, 71, 13, 10, 26, 10};
        String photo = "data:image/png;base64," + Base64.getEncoder().encodeToString(pngSignature);
        var saved = service.updateDetails(1L,
                new ProfileDetailsRequest(" +375 ", "Юрист", "Отдел", "a@b.by", photo));
        assertEquals("+375", saved.phone());
        assertEquals(photo, saved.photoDataUrl());
        assertThrows(ResponseStatusException.class, () -> service.updateDetails(1L,
                new ProfileDetailsRequest("", "", "", "", "data:image/png;base64,PHN2Zz4=")));
        byte[] oversized = new byte[2 * 1024 * 1024 + 1];
        System.arraycopy(pngSignature, 0, oversized, 0, pngSignature.length);
        String oversizedPhoto = "data:image/png;base64," + Base64.getEncoder().encodeToString(oversized);
        assertThrows(ResponseStatusException.class, () -> service.updateDetails(1L,
                new ProfileDetailsRequest("", "", "", "", oversizedPhoto)));
    }
}
