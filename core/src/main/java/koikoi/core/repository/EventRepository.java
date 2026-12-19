package koikoi.core.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import koikoi.core.event.Event;

/** {@link #findById} 與列表只帶統計數字；需要報名紀錄時用 {@link #findForUpdate}。 */
public interface EventRepository extends Repository<String, Event> {
    String nextId();

    /** 載入活動與全部報名紀錄，並鎖住此活動直到交易結束（報名、報到用）。 */
    Optional<Event> findForUpdate(String id);

    /** 還沒結束、沒取消的活動，依開始時間排序。 */
    List<Event> findUpcoming(LocalDateTime now);

    /** 單位的所有活動，依開始時間排序。 */
    List<Event> findByUnit(String unitId);
}
