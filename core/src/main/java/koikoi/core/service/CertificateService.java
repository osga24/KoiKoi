package koikoi.core.service;

import java.time.Clock;
import java.time.LocalDateTime;

import koikoi.core.event.Registration;
import koikoi.core.exception.NotFoundException;
import koikoi.core.exception.ValidationException;
import koikoi.core.profile.Certificate;
import koikoi.core.profile.CertificateState;
import koikoi.core.repository.RegistrationRepository;
import koikoi.core.repository.SurveyRepository;
import koikoi.core.repository.UserRepository;
import koikoi.core.survey.Survey;
import koikoi.core.user.Student;
import koikoi.core.user.User;

/**
 * 參與證明（PRF-04）：報到過的參加者在活動結束後取得，附驗證網址供他人查核。
 * 主辦者可要求先填回饋問卷；這只管能不能取得，已經發出的證明只在報到被撤銷、取消報名或活動取消時失效。
 */
public class CertificateService {
    private final RegistrationRepository registrations;
    private final SurveyRepository surveys;
    private final UserRepository users;
    private final Clock clock;

    public CertificateService(RegistrationRepository registrations, SurveyRepository surveys, UserRepository users,
            Clock clock) {
        this.registrations = registrations;
        this.surveys = surveys;
        this.users = users;
        this.clock = clock;
    }

    /** 活動頁：沒報到、還沒結束為 null。 */
    public CertificateState stateFor(Registration registration) {
        if (registration == null || !attended(registration)
                || now().isBefore(registration.getEvent().getEndTime())) {
            return null;
        }
        String eventId = registration.getEvent().getId();
        boolean blocked = surveys.findById(eventId).filter(Survey::isRequiredForCertificate).isPresent()
                && !surveys.hasAnswered(eventId, registration.getStudent().getId());
        return blocked ? CertificateState.NEEDS_FEEDBACK : CertificateState.AVAILABLE;
    }

    /** 取得參與證明；已經取得過就回傳同一張。 */
    public Certificate issue(User user, String eventId) {
        Registration registration = user instanceof Student student ? registrationOf(student, eventId) : null;
        CertificateState state = stateFor(registration);
        if (state == null) {
            throw new ValidationException("報到過的參加者在活動結束後才能取得參與證明");
        }
        if (state == CertificateState.NEEDS_FEEDBACK) {
            throw new ValidationException(state.getLabel());
        }
        return registrations.issueCertificate(registration, now());
    }

    /** 驗證網址（不需登入）：找不到驗證碼丟出 {@link NotFoundException}。 */
    public Verification verify(String code) {
        Certificate certificate = registrations.findCertificate(code)
                .orElseThrow(() -> new NotFoundException("找不到這張參與證明"));
        Registration registration = users.findById(certificate.userId())
                .filter(Student.class::isInstance).map(Student.class::cast)
                .map(student -> registrationOf(student, certificate.eventId()))
                .orElseThrow(() -> new NotFoundException("找不到這張參與證明"));
        return new Verification(certificate, registration, attended(registration));
    }

    /** {@code valid} 為 false 表示報到被撤銷、取消報名或活動已取消。 */
    public record Verification(Certificate certificate, Registration registration, boolean valid) {
    }

    private Registration registrationOf(Student student, String eventId) {
        return registrations.findByStudent(student).stream()
                .filter(r -> r.getEvent().getId().equals(eventId))
                .findFirst().orElse(null);
    }

    private static boolean attended(Registration r) {
        return r.isActive() && r.isCheckedIn() && !r.getEvent().isCancelled();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
