package koikoi.core.exception;

public class AlreadyRegisteredException extends RegistrationException {
    public AlreadyRegisteredException() {
        super("已經報名過此活動");
    }
}
