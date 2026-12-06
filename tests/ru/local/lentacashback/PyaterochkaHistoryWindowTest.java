package ru.local.lentacashback;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.Set;

public final class PyaterochkaHistoryWindowTest {
    public static void main(String[] args) {
        for (LocalDate today = LocalDate.of(2024, 1, 1);
             today.isBefore(LocalDate.of(2028, 1, 1)); today = today.plusDays(1)) {
            PyaterochkaHistoryWindow window = new PyaterochkaHistoryWindow(today);
            Set<YearMonth> selected = new HashSet<>();
            for (int i = 0; i < window.monthCount; i++) selected.add(YearMonth.from(window.month(i)));
            check(java.time.temporal.ChronoUnit.DAYS.between(window.start,window.end)==89,"Window is not exactly 90 inclusive days");
            for (int age = 0; age < 90; age++) {
                LocalDate date = today.minusDays(age);
                check(window.contains(date.toString()), "Missing day " + date + " for " + today);
                check(selected.contains(YearMonth.from(date)), "Missing month " + date + " for " + today);
            }
            check(!window.contains(today.minusDays(90).toString()), "Old receipt included for " + today);
            check(!window.contains(today.plusDays(1).toString()), "Future receipt included for " + today);
            check(!window.contains(""), "Missing date accepted");
            check(!window.contains("2026-02-30"), "Invalid date accepted");
            check(selected.size() == window.monthCount, "Duplicate months for " + today);
            check(YearMonth.from(window.month(window.monthCount - 1)).equals(YearMonth.from(window.start)), "Wrong last month");
        }
        PyaterochkaHistoryWindow september = new PyaterochkaHistoryWindow(LocalDate.of(2026, 9, 28));
        check(september.start.equals(LocalDate.of(2026, 7, 1)), "Wrong September cutoff");
        check(september.monthCount == 3, "Only July through September must be loaded");
        PyaterochkaHistoryWindow february = new PyaterochkaHistoryWindow(LocalDate.of(2026, 2, 1));
        check(february.monthCount == 4, "Four months intersect 90 days");
        check(february.month(3).equals(LocalDate.of(2025, 11, 1)), "Wrong year when crossing January");
        System.out.println("PASS: 90-day inclusive boundaries and month coverage for every day in 2024-2027.");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
