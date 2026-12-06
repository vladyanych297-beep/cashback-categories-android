package ru.local.lentacashback;

import java.time.LocalDate;

final class AnalysisWindow {
    static final int DAYS = 90;
    private AnalysisWindow() {}
    static LocalDate start(LocalDate today) { return today.minusDays(DAYS - 1); }
}
