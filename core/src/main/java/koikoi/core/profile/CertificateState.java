package koikoi.core.profile;

/** 報到過且活動已結束的參加者能不能取得參與證明；說明可直接顯示，也是不能取得時的錯誤訊息。 */
public enum CertificateState {
    AVAILABLE("可以取得參與證明"),
    NEEDS_FEEDBACK("填寫回饋問卷後才能取得參與證明");

    private final String label;

    CertificateState(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
