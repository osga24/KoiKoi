package koikoi.core.notify;

import java.util.List;

import koikoi.core.user.User;

/** 通知管道。實作不得丟例外，也不得拖慢呼叫端（要送就丟到背景）。 */
public interface NotificationChannel {
    void send(List<? extends User> recipients, Notification notification);
}
