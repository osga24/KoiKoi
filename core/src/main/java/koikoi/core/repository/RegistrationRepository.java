package koikoi.core.repository;

import java.util.List;

import koikoi.core.event.Registration;
import koikoi.core.user.Student;

public interface RegistrationRepository {
    /** 新增或更新（同一學生同一活動只有一筆）。 */
    void save(Registration registration);

    /** 只在尚未報到時寫入報到資料；回傳 false 表示已經有人先完成報到。 */
    boolean markCheckedIn(Registration registration);

    /** 學生的所有報名紀錄，各自帶著活動與單位。 */
    List<Registration> findByStudent(Student student);
}
