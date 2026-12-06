package ru.local.lentacashback;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A checked box in an editable form is not evidence of a server-side save. */
final class SelectionResult {
    static boolean saved(String approvedPeriod, String actualPeriod, boolean readOnly, List<String> approved, List<String> actual) {
        if (!readOnly || approvedPeriod.isEmpty() || !approvedPeriod.equals(actualPeriod) || approved.isEmpty()) return false;
        Set<String> expected = new HashSet<>(approved), selected = new HashSet<>(actual);
        return expected.size() == approved.size() && selected.size() == actual.size() && expected.equals(selected);
    }
}
