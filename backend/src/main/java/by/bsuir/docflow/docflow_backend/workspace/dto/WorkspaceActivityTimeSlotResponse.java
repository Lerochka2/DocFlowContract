package by.bsuir.docflow.docflow_backend.workspace.dto;

import java.time.LocalDate;

/** передаёт показатели активности по времени суток. */
public record WorkspaceActivityTimeSlotResponse(
        LocalDate date,
        int startHour,
        long documentCount
) {
}