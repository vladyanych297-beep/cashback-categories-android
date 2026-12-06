package ru.local.lentacashback;
import java.util.Arrays;
import java.util.Collections;

public final class SelectionResultTest {
    public static void main(String[] args) {
        check(SelectionResult.saved("2026-11", "2026-11", true, Arrays.asList("Вода", "Сыр"), Arrays.asList("Сыр", "Вода")));
        check(!SelectionResult.saved("2026-11", "2026-12", true, Arrays.asList("Вода"), Arrays.asList("Вода")));
        check(!SelectionResult.saved("2026-11", "2026-11", false, Arrays.asList("Вода"), Arrays.asList("Вода")));
        check(!SelectionResult.saved("2026-11", "2026-11", true, Arrays.asList("Вода"), Arrays.asList("Сыр")));
        check(!SelectionResult.saved("2026-11", "2026-11", true, Arrays.asList("Вода"), Arrays.asList("Вода", "Сыр")));
        check(!SelectionResult.saved("", "", true, Arrays.asList("Вода"), Arrays.asList("Вода")));
        check(!SelectionResult.saved("2026-11", "2026-11", true, Collections.emptyList(), Collections.emptyList()));
        check(!SelectionResult.saved("2026-11", "2026-11", true, Arrays.asList("Вода"), Arrays.asList("Вода", "Вода")));
        System.out.println("PASS: exact persisted selection, closed form, period match and duplicates.");
    }
    private static void check(boolean value) { if (!value) throw new AssertionError("Saved selection check failed"); }
}
