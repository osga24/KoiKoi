package koikoi.core.exception;

public class EventFullException extends RegistrationException {
    public EventFullException() {
        super("活動已額滿");
    }
}
