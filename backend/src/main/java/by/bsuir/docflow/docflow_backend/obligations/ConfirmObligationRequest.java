package by.bsuir.docflow.docflow_backend.obligations;

import java.time.LocalDate;

/** подтверждённая человеком дата и явная ссылка на заменяемую задачу. */
public record ConfirmObligationRequest(LocalDate dueDate, Long supersedesId) { }
