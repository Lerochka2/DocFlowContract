package by.bsuir.docflow.docflow_backend.documents.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** сопоставляет фрагменты текста двух PDF и сохраняет номера их страниц. */
@Component
public class VersionTextDiffer {
    private static final int MAX_CLAUSES = 2500;

    public record Change(String kind, String oldText, String newText, Integer oldPage, Integer newPage) {}

    private record Clause(String text, String key, int page) {}

    public List<Change> compare(List<String> oldPages, List<String> newPages) {
        List<Clause> oldClauses = clauses(oldPages);
        List<Clause> newClauses = clauses(newPages);
        if (oldClauses.isEmpty() || newClauses.isEmpty()) {
            throw new IllegalArgumentException("Не удалось извлечь текст обеих версий PDF для сравнения");
        }
        if (oldClauses.size() > MAX_CLAUSES || newClauses.size() > MAX_CLAUSES) {
            throw new IllegalArgumentException("Документ слишком большой для сравнения текста");
        }

        int[][] distance = new int[oldClauses.size() + 1][newClauses.size() + 1];
        for (int i = oldClauses.size() - 1; i >= 0; i--) {
            for (int j = newClauses.size() - 1; j >= 0; j--) {
                distance[i][j] = oldClauses.get(i).key.equals(newClauses.get(j).key)
                        ? 1 + distance[i + 1][j + 1]
                        : Math.max(distance[i + 1][j], distance[i][j + 1]);
            }
        }

        List<Change> changes = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < oldClauses.size() || j < newClauses.size()) {
            if (i < oldClauses.size() && j < newClauses.size()
                    && oldClauses.get(i).key.equals(newClauses.get(j).key)) {
                i++;
                j++;
                continue;
            }
            List<Clause> removed = new ArrayList<>();
            List<Clause> added = new ArrayList<>();
            while (i < oldClauses.size() || j < newClauses.size()) {
                if (i < oldClauses.size() && j < newClauses.size()
                        && oldClauses.get(i).key.equals(newClauses.get(j).key)) {
                    break;
                }
                if (j < newClauses.size() && (i == oldClauses.size()
                        || distance[i][j + 1] >= distance[i + 1][j])) {
                    added.add(newClauses.get(j++));
                } else {
                    removed.add(oldClauses.get(i++));
                }
            }
            int count = Math.max(removed.size(), added.size());
            for (int index = 0; index < count; index++) {
                Clause before = index < removed.size() ? removed.get(index) : null;
                Clause after = index < added.size() ? added.get(index) : null;
                changes.add(new Change(before != null && after != null ? "MODIFIED"
                        : before != null ? "REMOVED" : "ADDED",
                        before == null ? null : before.text,
                        after == null ? null : after.text,
                        before == null ? null : before.page,
                        after == null ? null : after.page));
            }
        }
        return changes;
    }

    private List<Clause> clauses(List<String> pages) {
        List<Clause> result = new ArrayList<>();
        if (pages == null) {
            return result;
        }
        for (int page = 0; page < pages.size(); page++) {
            if (pages.get(page) == null) {
                continue;
            }
            String normalized = pages.get(page).replace('\u00a0', ' ')
                    .replace('\u00ad', '-').replaceAll("\\s+", " ").trim();
            for (String part : normalized.split("(?<=[.!?;])\\s+")) {
                String text = part.trim();
                if (!text.isEmpty()) {
                    result.add(new Clause(text, text.toLowerCase(Locale.ROOT), page + 1));
                }
            }
        }
        return result;
    }
}
