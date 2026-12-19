package koikoi.core.exception;

public class NotRegisteredException extends RegistrationException {
    public NotRegisteredException() {
        super("未報名此活動");
    }
}
