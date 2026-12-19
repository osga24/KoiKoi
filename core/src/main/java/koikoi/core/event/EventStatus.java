package koikoi.core.event;

/** 活動狀態，依 {@link Event#statusAt} 計算而得。 */
public enum EventStatus {
    CANCELLED("已取消"),
    ENDED("已結束"),
    ONGOING("進行中"),
    FULL("額滿"),
    OPEN("開放報名");

    private final String label;

    EventStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
