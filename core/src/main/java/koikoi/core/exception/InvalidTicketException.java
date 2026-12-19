package koikoi.core.exception;

public class InvalidTicketException extends CheckInException {
    public InvalidTicketException() {
        super("無效的報到碼");
    }
}
