package by.bsuir.docflow.docflow_backend.workspace.dto;

import java.time.LocalDate;

/** передаёт показатели активности за один день. */
public record WorkspaceActivityDayResponse(
        LocalDate date,
        long documentCount
) {
}