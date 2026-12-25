package koikoi.core.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import koikoi.core.event.Registration;
import koikoi.core.profile.Certificate;
import koikoi.core.user.Student;

public interface RegistrationRepository {
    /** 新增或更新（同一學生同一活動只有一筆）。 */
    void save(Registration registration);

    /** 只在尚未報到時寫入報到資料；回傳 false 表示已經有人先完成報到。 */
    boolean markCheckedIn(Registration registration);

    /** 學生的所有報名紀錄，各自帶著活動與單位。 */
    List<Registration> findByStudent(Student student);

    /** 發參與證明：這筆報名已經有就回傳原本那張，沒有才產生隨機驗證碼。 */
    Certificate issueCertificate(Registration registration, LocalDateTime now);

    Optional<Certificate> findCertificate(String code);
}
