package by.bsuir.docflow.docflow_backend.obligations;

import by.bsuir.docflow.docflow_backend.documents.model.DocumentPageText;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** осторожно выделяет только явно датированные обязательства для проверки человеком. */
@Component
public class ObligationTextExtractor {
    private static final String DATE = "(\\d{1,2}[./-]\\d{1,2}[./-]\\d{4})";
    private static final Pattern PAYMENT = Pattern.compile(
            "(?iu)(?:оплат\\p{L}*|плат[её]ж\\p{L}*)[^.;!?]{0,100}?(?:не позднее|до|по)\\s+" + DATE);
    private static final Pattern DELIVERY = Pattern.compile(
            "(?iu)(?:постав\\p{L}*|передач\\p{L}*\\s+товар\\p{L}*)[^.;!?]{0,100}?(?:не позднее|до|по)\\s+" + DATE);
    private static final Pattern VALIDITY = Pattern.compile(
            "(?iu)(?:срок\\s+действия|договор\\s+действует|продлит\\p{L}*\\s+срок|продлевается)[^.;!?]{0,120}?(?:до|по)\\s+" + DATE);
    private static final Pattern RELATIVE_PAYMENT = Pattern.compile(
            "(?iu)(?:оплат\\p{L}*|плат[её]ж\\p{L}*)[^.;!?]{0,100}?"
                    + "(?:в\\s+течение|не\\s+позднее)\\s+\\d{1,3}\\s+"
                    + "(?:рабочих\\s+|календарных\\s+)?(?:дн\\p{L}*|месяц\\p{L}*)");
    private static final Pattern RELATIVE_DELIVERY = Pattern.compile(
            "(?iu)(?:постав\\p{L}*|передач\\p{L}*\\s+товар\\p{L}*)[^.;!?]{0,100}?"
                    + "(?:в\\s+течение|не\\s+позднее)\\s+\\d{1,3}\\s+"
                    + "(?:рабочих\\s+|календарных\\s+)?(?:дн\\p{L}*|месяц\\p{L}*)");
    private static final Pattern NEGATION = Pattern.compile(
            "(?iu)(?:не\\s+(?:предусмотрен\\p{L}*|применяется|установлен\\p{L}*|подлежит)|"
                    + "(?:ранее|предыдущий)\\s+срок)");
    private static final DateTimeFormatter NUMERIC_DATE = DateTimeFormatter.ofPattern("d.M.uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    public List<ExtractedObligation> extract(List<DocumentPageText> pages) {
        if (pages == null || pages.isEmpty()) return List.of();
        List<ExtractedObligation> result = new ArrayList<>();
        for (DocumentPageText page : pages) {
            if (page == null || page.getText() == null || page.getPageNumber() == null) continue;
            // точка внутри даты не заканчивает предложение; соседнее условие не влияет на выбор срока
            for (String clause : page.getText().replace('\n', ' ').split("\\.(?=\\s+[А-ЯЁ])|;(?=\\s*)")) {
                String excerpt = clause.trim().replaceAll("\\s+", " ");
                if (excerpt.isEmpty() || NEGATION.matcher(excerpt).find()) continue;
                int previousCount = result.size();
                match(result, ObligationKind.PAYMENT, PAYMENT, excerpt, page.getPageNumber());
                if (result.size() == previousCount) matchRelative(result, ObligationKind.PAYMENT,
                        RELATIVE_PAYMENT, excerpt, page.getPageNumber());
                previousCount = result.size();
                match(result, ObligationKind.DELIVERY, DELIVERY, excerpt, page.getPageNumber());
                if (result.size() == previousCount) matchRelative(result, ObligationKind.DELIVERY,
                        RELATIVE_DELIVERY, excerpt, page.getPageNumber());
                match(result, ObligationKind.VALIDITY, VALIDITY, excerpt, page.getPageNumber());
            }
        }
        return List.copyOf(result);
    }

    private void matchRelative(List<ExtractedObligation> result, ObligationKind kind,
                               Pattern pattern, String excerpt, int pageNumber) {
        if (pattern.matcher(excerpt).find()) {
            result.add(new ExtractedObligation(kind, null, pageNumber,
                    excerpt.length() <= 500 ? excerpt : excerpt.substring(0, 500)));
        }
    }

    private void match(List<ExtractedObligation> result, ObligationKind kind,
                       Pattern pattern, String excerpt, int pageNumber) {
        Matcher matcher = pattern.matcher(excerpt);
        if (!matcher.find()) return;
        String rawDate = matcher.group(1).replace('/', '.').replace('-', '.');
        try {
            LocalDate dueDate = LocalDate.parse(rawDate, NUMERIC_DATE);
            result.add(new ExtractedObligation(kind, dueDate, pageNumber,
                    excerpt.length() <= 500 ? excerpt : excerpt.substring(0, 500)));
        } catch (DateTimeParseException ignored) {
            // некорректную или неявную дату не заменяем догадкой
        }
    }
}
