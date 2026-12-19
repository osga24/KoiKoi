package koikoi.core.event;

import java.time.LocalDateTime;

import koikoi.core.user.Action;
import koikoi.core.user.User;

/**
 * 一位使用者看到的活動：自己的報名，以及現在可以做什麼。
 *
 * @param registration 這位使用者的報名紀錄（含已取消）；沒報名或未登入為 null
 * @param canManage    可以編輯、看名單、掃描
 * @param canRegister  現在按「報名」會被接受
 * @param canCancel    現在可以取消報名
 */
public record EventView(Event event, Registration registration, boolean canManage, boolean canRegister,
        boolean canCancel) {

    /** @param user 未登入為 null */
    public static EventView of(Event event, User user, Registration registration, LocalDateTime now) {
        boolean active = registration != null && registration.isActive();
        boolean canRegister = user != null && user.canRegister() && !user.needsWelcome() && !active
                && event.statusAt(now) == EventStatus.OPEN;
        boolean canCancel = active && !registration.isCheckedIn() && event.acceptsChanges(now);
        boolean canManage = user != null && user.can(Action.EDIT_EVENT, event.getUnit());
        return new EventView(event, registration, canManage, canRegister, canCancel);
    }
}
