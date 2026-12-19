package koikoi.core.event;

/** 報名者在個人紀錄中看到的狀態。 */
public enum ParticipationState {
    UPCOMING("即將參加"),
    ATTENDED("已報到"),
    ABSENT("缺席"),
    CANCELLED("已取消"),
    EVENT_CANCELLED("活動已取消");

    private final String label;

    ParticipationState(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
