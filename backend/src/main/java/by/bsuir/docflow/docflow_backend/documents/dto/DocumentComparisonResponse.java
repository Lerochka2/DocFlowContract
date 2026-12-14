package by.bsuir.docflow.docflow_backend.documents.dto;

import java.time.LocalDate;
import java.util.List;

/** передаёт результат сравнения дополнительного документа с договором. */
public record DocumentComparisonResponse(

        Long additionalDocumentId,
        String additionalDocumentType,
        String additionalDocumentNumber,
        LocalDate additionalDocumentDate,

        Long contractDocumentId,
        String contractDocumentNumber,
        LocalDate contractDocumentDate,

        Boolean referencedContractMatches,

        int changedFieldsCount,

        List<FieldComparison> comparisons
) {

    /** передаёт сравнение одного реквизита двух документов. */
    public record FieldComparison(
            String field,
            String label,
            String contractValue,
            String additionalValue,
            String status
    ) {
    }
}