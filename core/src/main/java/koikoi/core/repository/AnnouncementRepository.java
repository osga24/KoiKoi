package koikoi.core.repository;

import java.time.LocalDate;
import java.util.List;

import koikoi.core.announcement.Announcement;

public interface AnnouncementRepository extends Repository<String, Announcement> {
    String nextId();

    /** 顯示期限在 {@code today} 當天或之後的公告（含停用單位），依發布時間新到舊。 */
    List<Announcement> findShownOn(LocalDate today);
}
