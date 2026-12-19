package koikoi.core.support;

import java.util.ArrayList;
import java.util.List;

import koikoi.core.notify.Notification;
import koikoi.core.notify.NotificationChannel;
import koikoi.core.user.User;

public class RecordingNotificationChannel implements NotificationChannel {
    public record Sent(List<User> recipients, Notification notification) {
    }

    public final List<Sent> sent = new ArrayList<>();

    @Override
    public void send(List<? extends User> recipients, Notification notification) {
        sent.add(new Sent(List.copyOf(recipients), notification));
    }
}
