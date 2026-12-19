package koikoi.core.exception;

import koikoi.core.event.Registration;

/** 已報到；帶著原本的報到紀錄，讓掃描畫面顯示報到時間。 */
public class AlreadyCheckedInException extends CheckInException {
    private final transient Registration registration;

    public AlreadyCheckedInException(Registration registration) {
        super("已報到");
        this.registration = registration;
    }

    public Registration getRegistration() {
        return registration;
    }
}
