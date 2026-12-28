package by.bsuir.docflow.docflow_backend.obligations;

import by.bsuir.docflow.docflow_backend.documents.model.DocumentPageText;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ObligationTextExtractorTest {
    private final ObligationTextExtractor extractor = new ObligationTextExtractor();

    @Test
    void findsPaymentDeliveryAndValidityWithSourcePages() {
        var found = extractor.extract(List.of(
                page(1, "Покупатель обязан оплатить товар не позднее 15.03.2027. Поставка товара осуществляется до 20.04.2027."),
                page(3, "Настоящий договор действует до 31.12.2027.")));

        assertEquals(List.of(ObligationKind.PAYMENT, ObligationKind.DELIVERY, ObligationKind.VALIDITY),
                found.stream().map(ExtractedObligation::kind).toList());
        assertEquals(List.of(LocalDate.of(2027, 3, 15), LocalDate.of(2027, 4, 20), LocalDate.of(2027, 12, 31)),
                found.stream().map(ExtractedObligation::dueDate).toList());
        assertEquals(List.of(1, 1, 3), found.stream().map(ExtractedObligation::pageNumber).toList());
    }

    @Test
    void ignoresHeaderDatesAndNegatedObligations() {
        var found = extractor.extract(List.of(page(1,
                "Договор от 01.01.2027. Оплата до 02.02.2027 не предусмотрена. "
                        + "Дата составления приложения 03.03.2027. Срок поставки определяется отдельной заявкой.")));
        assertEquals(List.of(), found);
    }

    @Test
    void skipsInvalidCalendarDatesInsteadOfInventingDeadline() {
        var found = extractor.extract(List.of(page(1, "Оплата производится до 31.02.2027.")));
        assertEquals(List.of(), found);
    }

    @Test
    void surfacesRelativePaymentTermWithoutInventingCalendarDate() {
        var found = extractor.extract(List.of(page(4,
                "Оплата производится в течение 10 рабочих дней после подписания акта.")));
        assertEquals(1, found.size());
        assertEquals(ObligationKind.PAYMENT, found.getFirst().kind());
        assertEquals(null, found.getFirst().dueDate());
        assertEquals(4, found.getFirst().pageNumber());
    }

    private DocumentPageText page(int number, String text) {
        var page = new DocumentPageText();
        page.setPageNumber(number);
        page.setText(text);
        return page;
    }
}
