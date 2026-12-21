package by.bsuir.docflow.docflow_backend.documents.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VersionTextDifferTest {

    @Test
    void findsChangedClauseOnItsRealPdfPage() {
        var differ = new VersionTextDiffer();
        var changes = differ.compare(
                List.of("Договор № 1. Стоимость составляет 100 BYN.", "", "Срок действия до 31.12.2026."),
                List.of("Договор № 1. Стоимость составляет 150 BYN.", "", "Срок действия до 31.12.2027.")
        );

        assertEquals(2, changes.size());
        assertEquals("MODIFIED", changes.get(0).kind());
        assertEquals(1, changes.get(0).oldPage());
        assertEquals(1, changes.get(0).newPage());
        assertEquals(3, changes.get(1).oldPage());
        assertEquals(3, changes.get(1).newPage());
    }

    @Test
    void ignoresWhitespaceAndMovedUnchangedClause() {
        var differ = new VersionTextDiffer();
        assertTrue(differ.compare(
                List.of("Поставка товара.  Оплата в течение 10 дней."),
                List.of("Поставка товара.\nОплата в течение 10 дней.")
        ).isEmpty());
    }

    @Test
    void doesNotPresentEmptyOcrTextAsNoChanges() {
        var differ = new VersionTextDiffer();
        assertThrows(IllegalArgumentException.class,
                () -> differ.compare(List.of(""), List.of("Договор")));
    }
}
