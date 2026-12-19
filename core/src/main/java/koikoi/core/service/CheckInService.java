package koikoi.core.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;

import koikoi.core.audit.AuditLog;
import koikoi.core.checkin.CheckInMethod;
import koikoi.core.checkin.ManualCheckIn;
import koikoi.core.checkin.RollingCode;
import koikoi.core.checkin.RollingQrCheckIn;
import koikoi.core.checkin.Ticket;
import koikoi.core.event.Event;
import koikoi.core.event.Registration;
import koikoi.core.exception.AlreadyCheckedInException;
import koikoi.core.exception.CheckInClosedException;
import koikoi.core.exception.NotFoundException;
import koikoi.core.exception.NotRegisteredException;
import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.repository.EventRepository;
import koikoi.core.repository.RegistrationRepository;
import koikoi.core.repository.TicketRepository;
import koikoi.core.repository.TransactionRunner;
import koikoi.core.user.Action;
import koikoi.core.user.Student;
import koikoi.core.user.User;

/** 動態報到碼、掃描報到、手動報到與撤銷。 */
public class CheckInService {
    private final EventRepository events;
    private final RegistrationRepository registrations;
    private final TicketRepository tickets;
    private final RollingCode rollingCode;
    private final TransactionRunner tx;
    private final AuditLog audit;
    private final Clock clock;
    private final CheckInMethod qr;
    private final CheckInMethod manual = new ManualCheckIn();

    public CheckInService(EventRepository events, RegistrationRepository registrations, TicketRepository tickets,
            RollingCode rollingCode, TransactionRunner tx, AuditLog audit, Clock clock) {
        this.events = events;
        this.registrations = registrations;
        this.tickets = tickets;
        this.rollingCode = rollingCode;
        this.tx = tx;
        this.audit = audit;
        this.clock = clock;
        this.qr = new RollingQrCheckIn(tickets, rollingCode);
    }

    /** 學生目前的報到碼（QR code 內容）；第一次使用時發票。 */
    public String currentCode(User user) {
        if (!(user instanceof Student student)) {
            throw new PermissionDeniedException("只有學生有報到碼");
        }
        // shortcut: 同一人兩個請求同時第一次取碼時，其中一個會撞到 tickets.user_id 唯一約束而失敗，前端 15 秒後重試即可
        Ticket ticket = tickets.findByOwner(student).orElseGet(() -> tx.inTransaction(() -> {
            Ticket issued = Ticket.issue(student);
            tickets.save(issued);
            return issued;
        }));
        return rollingCode.codeFor(ticket, RollingCode.stepAt(clock.instant()));
    }

    /** 掃描 QR code 報到。 */
    public Registration scan(User operator, String eventId, String code) {
        return checkIn(operator, eventId, qr, code);
    }

    /** 以學號手動報到，寫入稽核紀錄。 */
    public Registration manual(User operator, String eventId, String studentId) {
        return tx.inTransaction(() -> {
            Registration registration = checkIn(operator, eventId, manual, studentId);
            audit.append(operator, "MANUAL_CHECK_IN", eventId, registration.getStudent().getStudentId());
            return registration;
        });
    }

    /** 撤銷誤報到，需填原因，寫入稽核紀錄。 */
    public void undo(User operator, String eventId, String userId, String reason) {
        tx.inTransaction(() -> {
            Event event = lock(eventId);
            operator.require(Action.CHECK_IN, event.getUnit());
            if (!event.isManualCheckInOpen(now())) {
                throw new CheckInClosedException();
            }
            Registration registration = event.activeRegistrations().stream()
                    .filter(r -> r.getStudent().getId().equals(userId))
                    .findFirst()
                    .orElseThrow(NotRegisteredException::new);
            registration.undoCheckIn(operator, reason);
            registrations.save(registration);
            audit.append(operator, "UNDO_CHECK_IN", eventId,
                    registration.getStudent().getStudentId() + " " + reason.strip());
        });
    }

    /** 取得活動（含統計數字）並確認操作者有報到權限，給掃描頁顯示人數。 */
    public Event checkInEvent(User operator, String eventId) {
        Event event = events.findById(eventId).orElseThrow(() -> new NotFoundException("找不到活動"));
        operator.require(Action.CHECK_IN, event.getUnit());
        return event;
    }

    /** 依規格 5.4 的順序檢查：權限、報到時間，其餘交給報到方式。 */
    private Registration checkIn(User operator, String eventId, CheckInMethod method, String input) {
        return tx.inTransaction(() -> {
            Event event = lock(eventId);
            operator.require(Action.CHECK_IN, event.getUnit());
            Instant instant = clock.instant();
            LocalDateTime now = LocalDateTime.ofInstant(instant, clock.getZone());
            if (!method.isOpen(event, now)) {
                throw new CheckInClosedException();
            }
            Registration registration = method.resolve(operator, event, input, instant);
            registration.checkIn(operator, method.type(), now);
            if (!registrations.markCheckedIn(registration)) {
                throw new AlreadyCheckedInException(registration);
            }
            return registration;
        });
    }

    private Event lock(String eventId) {
        return events.findForUpdate(eventId).orElseThrow(() -> new NotFoundException("找不到活動"));
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
