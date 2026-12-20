package koikoi.core.service;

import java.io.OutputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import koikoi.core.audit.AuditLog;
import koikoi.core.csv.ParticipantExporter;
import koikoi.core.csv.ParticipationExporter;
import koikoi.core.event.Event;
import koikoi.core.event.EventCategory;
import koikoi.core.event.EventDetails;
import koikoi.core.event.EventView;
import koikoi.core.event.Registration;
import koikoi.core.exception.NotFoundException;
import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.exception.RegistrationException;
import koikoi.core.exception.ValidationException;
import koikoi.core.notify.Notification;
import koikoi.core.notify.NotificationChannel;
import koikoi.core.profile.ParticipationSummary;
import koikoi.core.repository.EventRepository;
import koikoi.core.repository.RegistrationRepository;
import koikoi.core.repository.TransactionRunner;
import koikoi.core.repository.UnitRepository;
import koikoi.core.unit.Unit;
import koikoi.core.user.Action;
import koikoi.core.user.Student;
import koikoi.core.user.User;

/** 活動瀏覽、管理與報名。 */
public class EventService {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("M/d HH:mm");
    /** 邀請碼最短 4 字，不限次數就能暴力猜；學生帳號要學校信箱，每人每場 10 次夠擋。 */
    static final int MAX_WRONG_INVITES = 10;

    private final EventRepository events;
    private final UnitRepository units;
    private final RegistrationRepository registrations;
    private final TransactionRunner tx;
    private final AuditLog audit;
    private final NotificationChannel notifications;
    private final Clock clock;
    // shortcut: 猜錯次數只記在記憶體，重開伺服器歸零；要跨重開或多台伺服器時改存資料庫
    private final Map<String, Integer> wrongInvites = new ConcurrentHashMap<>();

    public EventService(EventRepository events, UnitRepository units, RegistrationRepository registrations,
            TransactionRunner tx, AuditLog audit, NotificationChannel notifications, Clock clock) {
        this.events = events;
        this.units = units;
        this.registrations = registrations;
        this.tx = tx;
        this.audit = audit;
        this.notifications = notifications;
        this.clock = clock;
    }

    /** 首頁：還沒結束、沒取消的公開活動，依開始時間排序。私人活動只能從連結進入。 */
    public List<Event> upcoming() {
        return events.findUpcoming(now()).stream().filter(e -> !e.isInviteOnly()).toList();
    }

    /** 在即將舉行的活動中，依關鍵字（標題、說明、地點、單位）、單位、分類與開始日期篩選；條件為 null 或空白表示不限。 */
    public List<Event> search(String keyword, String unitId, EventCategory category, LocalDate from, LocalDate to) {
        String q = keyword == null || keyword.isBlank() ? null : keyword.strip().toLowerCase(Locale.ROOT);
        return upcoming().stream()
                .filter(e -> q == null || Stream.of(e.getTitle(), e.getDescription(), e.getLocation(),
                        e.getUnit().getName()).anyMatch(s -> s.toLowerCase(Locale.ROOT).contains(q)))
                .filter(e -> unitId == null || unitId.isBlank() || e.getUnit().getId().equals(unitId))
                .filter(e -> category == null || e.getCategory() == category)
                .filter(e -> from == null || !e.getStartTime().toLocalDate().isBefore(from))
                .filter(e -> to == null || !e.getStartTime().toLocalDate().isAfter(to))
                .toList();
    }

    public Event find(String eventId) {
        return events.findById(eventId).orElseThrow(() -> new NotFoundException("找不到活動"));
    }

    /** 活動加上這位使用者的報名與可做的操作；未登入時 {@code user} 為 null。 */
    public EventView view(User user, String eventId) {
        Event event = find(eventId);
        Registration registration = user instanceof Student student
                ? registrations.findByStudent(student).stream()
                        .filter(r -> r.getEvent().getId().equals(eventId))
                        .findFirst().orElse(null)
                : null;
        return EventView.of(event, user, registration, now());
    }

    /** 單位的所有活動（含已結束與已取消），依開始時間排序。 */
    public List<Event> eventsOf(Unit unit) {
        return events.findByUnit(unit.getId());
    }

    /** 單位頁：單位的公開活動（含已結束與已取消）。 */
    public List<Event> publicEventsOf(Unit unit) {
        return eventsOf(unit).stream().filter(e -> !e.isInviteOnly()).toList();
    }

    public Event create(User operator, String unitId, EventDetails details) {
        Unit unit = units.findById(unitId).orElseThrow(() -> new NotFoundException("找不到單位"));
        operator.require(Action.EDIT_EVENT, unit);
        return tx.inTransaction(() -> {
            Event event = Event.create(events.nextId(), unit, details, operator.getId(), now());
            events.save(event);
            return event;
        });
    }

    /** 時間或地點有變時，commit 後通知已報名的學生（NTF-04）。 */
    public Event edit(User operator, String eventId, EventDetails details) {
        Notice notice = tx.inTransaction(() -> {
            Event event = lock(eventId);
            operator.require(Action.EDIT_EVENT, event.getUnit());
            EventDetails before = event.getDetails();
            event.edit(details, now());
            events.save(event);
            boolean moved = !before.startTime().equals(event.getStartTime())
                    || !before.endTime().equals(event.getEndTime())
                    || !before.location().equals(event.getLocation());
            return new Notice(event, moved ? attendees(event) : List.of());
        });
        Event event = notice.event();
        notify(notice.recipients(), event, "活動變更：" + event.getTitle(),
                "改為 " + WHEN.format(event.getStartTime()) + " 開始，地點：" + event.getLocation());
        return event;
    }

    /** 取消活動；報名紀錄保留，commit 後通知已報名的學生。 */
    public void cancelEvent(User operator, String eventId) {
        Notice notice = tx.inTransaction(() -> {
            Event event = lock(eventId);
            operator.require(Action.EDIT_EVENT, event.getUnit());
            event.markCancelled(now());
            events.save(event);
            return new Notice(event, attendees(event));
        });
        Event event = notice.event();
        notify(notice.recipients(), event, "活動取消：" + event.getTitle(),
                event.getUnit().getName() + "已取消原訂 " + WHEN.format(event.getStartTime()) + " 的活動");
    }

    /**
     * 報名；鎖住活動後才檢查名額，確保不超額。
     *
     * @param inviteCode 私人活動的邀請碼；公開活動忽略
     */
    public Registration register(User user, String eventId, String inviteCode) {
        Student student = requireStudent(user);
        if (student.needsWelcome()) {
            throw new ValidationException("請先完成首次登入設定");
        }
        return tx.inTransaction(() -> {
            Event event = lock(eventId);
            requireInvite(student, event, inviteCode);
            Registration registration = student.registerEvent(event, now());
            registrations.save(registration);
            return registration;
        });
    }

    public void cancelRegistration(User user, String eventId) {
        Student student = requireStudent(user);
        tx.inTransaction(() -> {
            Event event = lock(eventId);
            student.cancelEvent(event, now());
            registrations.save(event.registrationOf(student).orElseThrow());
        });
    }

    /** 報名名單（含報到狀態），依報名時間排序。 */
    public List<Registration> guests(User operator, String eventId) {
        return tx.inTransaction(() -> {
            Event event = lock(eventId);
            operator.require(Action.VIEW_GUESTS, event.getUnit());
            return event.activeRegistrations();
        });
    }

    /** 匯出報名名單 CSV，寫入稽核紀錄。 */
    public void exportGuests(User operator, String eventId, OutputStream out) {
        List<Registration> guests = guests(operator, eventId);
        new ParticipantExporter().write(guests, out);
        tx.inTransaction(() -> audit.append(operator, "EXPORT_GUESTS", eventId, guests.size() + " 筆"));
    }

    /** 我報名、還沒結束也沒取消的活動（含已報到），依開始時間排序。 */
    public List<Registration> myEvents(User user) {
        LocalDateTime now = now();
        return registrations.findByStudent(requireStudent(user)).stream()
                .filter(r -> r.isActive() && !r.getEvent().isCancelled() && now.isBefore(r.getEvent().getEndTime()))
                .sorted(Comparator.comparing(r -> r.getEvent().getStartTime()))
                .toList();
    }

    /** 個人參與紀錄與即將參加的活動；教職員不能報名，紀錄是空的。 */
    public ParticipationSummary participation(User user) {
        return ParticipationSummary.of(registrationsOf(user), now());
    }

    /** 公開個人檔案的參與紀錄：不列私人活動，別人不能從檔案找到只給受邀者的活動。 */
    public ParticipationSummary publicParticipation(User user) {
        return ParticipationSummary.of(
                registrationsOf(user).stream().filter(r -> !r.getEvent().isInviteOnly()).toList(), now());
    }

    private void requireInvite(Student student, Event event, String code) {
        String key = student.getId() + ":" + event.getId();
        if (wrongInvites.getOrDefault(key, 0) >= MAX_WRONG_INVITES) {
            throw new RegistrationException("邀請碼錯誤次數過多，請向主辦者確認");
        }
        try {
            event.requireInvite(code);
        } catch (RegistrationException e) {
            if (code != null && !code.isBlank()) {
                wrongInvites.merge(key, 1, Integer::sum);
            }
            throw e;
        }
    }

    private List<Registration> registrationsOf(User user) {
        return user instanceof Student student ? registrations.findByStudent(student) : List.of();
    }

    /** 匯出我的參與紀錄 CSV（已報到的活動）。 */
    public void exportParticipation(User user, OutputStream out) {
        new ParticipationExporter().write(participation(user).attended(), out);
    }

    private static List<Student> attendees(Event event) {
        return event.activeRegistrations().stream().map(Registration::getStudent).toList();
    }

    private void notify(List<Student> recipients, Event event, String title, String body) {
        if (!recipients.isEmpty()) {
            notifications.send(recipients, new Notification(title, body, "/events/" + event.getId()));
        }
    }

    private record Notice(Event event, List<Student> recipients) {
    }

    private Event lock(String eventId) {
        return events.findForUpdate(eventId).orElseThrow(() -> new NotFoundException("找不到活動"));
    }

    private static Student requireStudent(User user) {
        if (!(user instanceof Student student)) {
            throw new PermissionDeniedException("只有學生可以報名");
        }
        return student;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
