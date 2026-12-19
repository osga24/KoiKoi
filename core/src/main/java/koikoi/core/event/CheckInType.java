package koikoi.core.event;

public enum CheckInType {
    QR("掃描"),
    MANUAL("手動");

    private final String label;

    CheckInType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
