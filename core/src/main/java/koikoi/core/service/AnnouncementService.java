package koikoi.core.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import koikoi.core.announcement.Announcement;
import koikoi.core.audit.AuditLog;
import koikoi.core.exception.NotFoundException;
import koikoi.core.repository.AnnouncementRepository;
import koikoi.core.repository.TransactionRunner;
import koikoi.core.repository.UnitRepository;
import koikoi.core.unit.Unit;
import koikoi.core.user.Action;
import koikoi.core.user.User;

/** 單位公告：首頁列出還在期限內的公告，主辦者與管理員發布、刪除。 */
public class AnnouncementService {
    private final AnnouncementRepository announcements;
    private final UnitRepository units;
    private final TransactionRunner tx;
    private final AuditLog audit;
    private final Clock clock;

    public AnnouncementService(AnnouncementRepository announcements, UnitRepository units, TransactionRunner tx,
            AuditLog audit, Clock clock) {
        this.announcements = announcements;
        this.units = units;
        this.tx = tx;
        this.audit = audit;
        this.clock = clock;
    }

    /** 首頁：還在期限內、單位沒停用的公告，新到舊。 */
    public List<Announcement> active() {
        LocalDate today = now().toLocalDate();
        return announcements.findShownOn(today).stream().filter(a -> a.isShownOn(today)).toList();
    }

    /** 管理頁：使用者能發布公告的單位（管理員為全部）中，還在顯示的公告。 */
    public List<Announcement> managed(User user) {
        return active().stream().filter(a -> user.can(Action.POST_ANNOUNCEMENT, a.getUnit())).toList();
    }

    public Announcement post(User operator, String unitId, String title, String body, LocalDate showUntil) {
        Unit unit = units.findById(unitId).orElseThrow(() -> new NotFoundException("找不到單位"));
        operator.require(Action.POST_ANNOUNCEMENT, unit);
        return tx.inTransaction(() -> {
            Announcement announcement = Announcement.post(announcements.nextId(), unit, title, body, showUntil,
                    operator.getId(), now());
            announcements.save(announcement);
            audit.append(operator, "POST_ANNOUNCEMENT", announcement.getId(), announcement.getTitle());
            return announcement;
        });
    }

    public void remove(User operator, String announcementId) {
        tx.inTransaction(() -> {
            Announcement announcement = announcements.findById(announcementId)
                    .orElseThrow(() -> new NotFoundException("找不到公告"));
            operator.require(Action.POST_ANNOUNCEMENT, announcement.getUnit());
            announcements.delete(announcementId);
            audit.append(operator, "DELETE_ANNOUNCEMENT", announcementId, announcement.getTitle());
        });
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
