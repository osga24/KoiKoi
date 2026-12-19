package koikoi.core.unit;

import java.util.Arrays;
import java.util.Optional;

public enum UnitType {
    ADMINISTRATIVE("行政單位"),
    DEPARTMENT("系所"),
    STUDENT_ASSOCIATION("學生自治組織"),
    CLUB("社團");

    private final String label;

    UnitType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** 接受中文名稱（例：社團）或英文代碼（例：CLUB）。 */
    public static Optional<UnitType> parse(String text) {
        String t = text == null ? "" : text.strip();
        return Arrays.stream(values())
                .filter(v -> v.label.equals(t) || v.name().equalsIgnoreCase(t))
                .findFirst();
    }
}
