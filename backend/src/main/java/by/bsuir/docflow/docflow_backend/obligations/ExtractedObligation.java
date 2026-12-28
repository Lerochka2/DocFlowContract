package by.bsuir.docflow.docflow_backend.obligations;

import java.time.LocalDate;

/** предложение срока с номером страницы и исходной формулировкой. */
public record ExtractedObligation(ObligationKind kind, LocalDate dueDate,
                                  int pageNumber, String excerpt) { }
