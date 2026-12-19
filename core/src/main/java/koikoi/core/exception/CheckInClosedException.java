package koikoi.core.exception;

public class CheckInClosedException extends CheckInException {
    public CheckInClosedException() {
        super("不在報到時間");
    }
}
