package koikoi.core.exception;

public class TicketExpiredException extends CheckInException {
    public TicketExpiredException() {
        super("報到碼已過期");
    }
}
