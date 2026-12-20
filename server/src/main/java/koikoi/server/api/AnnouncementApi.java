package koikoi.server.api;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import koikoi.core.announcement.Announcement;
import koikoi.core.service.AnnouncementService;
import koikoi.core.user.User;
import koikoi.server.api.BrowseApi.UnitRef;

/** 單位公告：首頁的列表不需登入；發布、刪除在管理頁，權限同該單位的活動。 */
@RestController
@RequestMapping("/api")
public class AnnouncementApi {
    private final AnnouncementService announcements;

    public AnnouncementApi(AnnouncementService announcements) {
        this.announcements = announcements;
    }

    @GetMapping("/announcements")
    public List<AnnouncementInfo> active() {
        return announcements.active().stream().map(AnnouncementInfo::of).toList();
    }

    @GetMapping("/manage/announcements")
    public List<AnnouncementInfo> managed(User me) {
        return announcements.managed(me).stream().map(AnnouncementInfo::of).toList();
    }

    @PostMapping("/manage/announcements")
    public AnnouncementInfo post(User me, @RequestBody AnnouncementInput in) {
        return AnnouncementInfo.of(announcements.post(me, in.unitId(), in.title(), in.body(), in.showUntil()));
    }

    @DeleteMapping("/manage/announcements/{announcementId}")
    public ResponseEntity<Void> remove(User me, @PathVariable String announcementId) {
        announcements.remove(me, announcementId);
        return ResponseEntity.noContent().build();
    }

    public record AnnouncementInfo(String id, UnitRef unit, String title, String body, LocalDate showUntil,
            LocalDateTime createdAt) {
        static AnnouncementInfo of(Announcement a) {
            return new AnnouncementInfo(a.getId(), UnitRef.of(a.getUnit()), a.getTitle(), a.getBody(),
                    a.getShowUntil(), a.getCreatedAt());
        }
    }

    public record AnnouncementInput(String unitId, String title, String body, LocalDate showUntil) {
    }
}
