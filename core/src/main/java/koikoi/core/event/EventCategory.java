package koikoi.core.event;

/** 活動分類，給首頁篩選用。順序就是畫面上的順序。 */
public enum EventCategory {
    LECTURE("講座"),
    WORKSHOP("工作坊"),
    INFO_SESSION("說明會"),
    COMPETITION("競賽"),
    SERVICE("志工服務"),
    SPORTS("運動"),
    ARTS("藝文"),
    SOCIAL("交流聯誼"),
    OTHER("其他");

    private final String label;

    EventCategory(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
