package koikoi.core.survey;

/** 一位使用者對一份回饋問卷現在的狀態；說明可直接顯示，也是不能填寫時的錯誤訊息。 */
public enum FeedbackState {
    NOT_YET("尚未開放填寫"),
    OPEN("開放填寫"),
    ANSWERED("已經填寫過了"),
    CLOSED("已停止填寫"),
    NOT_ELIGIBLE("報到過的參加者才能填寫");

    private final String label;

    FeedbackState(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
