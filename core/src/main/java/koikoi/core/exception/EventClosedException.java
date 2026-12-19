package koikoi.core.exception;

public class EventClosedException extends RegistrationException {
    public EventClosedException() {
        super("活動目前不開放報名或取消");
    }
}
