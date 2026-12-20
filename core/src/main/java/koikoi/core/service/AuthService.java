package koikoi.core.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import koikoi.core.auth.Identity;
import koikoi.core.auth.IdentityResolver;
import koikoi.core.auth.MailSender;
import koikoi.core.auth.OtpStore;
import koikoi.core.exception.EmailNotAllowedException;
import koikoi.core.exception.InvalidOtpException;
import koikoi.core.exception.NotFoundException;
import koikoi.core.exception.ValidationException;
import koikoi.core.repository.MemberRepository;
import koikoi.core.repository.TransactionRunner;
import koikoi.core.repository.UserRepository;
import koikoi.core.user.AdminRole;
import koikoi.core.user.OrganizerRole;
import koikoi.core.user.Role;
import koikoi.core.user.Staff;
import koikoi.core.user.Student;
import koikoi.core.user.User;

/** 學校信箱驗證碼登入、每次請求載入目前使用者與角色，以及個人檔案的編輯與公開頁。 */
public class AuthService {
    private static final String LOGIN_CODE_HTML = resource("login-code.html");

    private final UserRepository users;
    private final MemberRepository members;
    private final TransactionRunner tx;
    private final OtpStore otp;
    private final IdentityResolver identities;
    private final MailSender mail;
    private final Clock clock;

    public AuthService(UserRepository users, MemberRepository members, TransactionRunner tx, OtpStore otp,
            IdentityResolver identities, MailSender mail, Clock clock) {
        this.users = users;
        this.members = members;
        this.tx = tx;
        this.otp = otp;
        this.identities = identities;
        this.mail = mail;
        this.clock = clock;
    }

    /** 寄出驗證碼；不符合登入資格時不寄信並說明原因。回傳正規化後的信箱。 */
    public String requestCode(String email) {
        Identity identity = identities.resolve(email)
                .orElseThrow(() -> new EmailNotAllowedException("請使用學校信箱登入"));
        requireAllowed(identity);
        String code = otp.issue(identity.email());
        mail.send(identity.email(), "KoiKoi 登入驗證碼：" + code,
                "你的驗證碼是 " + code + "，5 分鐘內有效。\n如果不是你本人操作，請忽略這封信。",
                LOGIN_CODE_HTML.replace("{{code}}", code));
        return identity.email();
    }

    /** 驗證碼正確時回傳使用者；第一次登入會建立帳號（之後要完成 {@link #completeWelcome}）。 */
    public User verifyCode(String email, String code) {
        Identity identity = identities.resolve(email).orElseThrow(InvalidOtpException::new);
        otp.verify(identity.email(), code);
        requireAllowed(identity);
        User user = tx.inTransaction(() -> users.findByEmail(identity.email()).orElseGet(() -> create(identity)));
        return withRoles(user);
    }

    /** 首次登入：填姓名並同意個資告知。 */
    public void completeWelcome(User user, String name, boolean consent) {
        if (!consent) {
            throw new ValidationException("請閱讀並同意個資告知");
        }
        user.completeWelcome(name, LocalDateTime.now(clock));
        tx.inTransaction(() -> users.save(user));
    }

    /** 編輯姓名、自我介紹、是否公開個人檔案與自訂 ID。 */
    public void updateProfile(User user, String name, String bio, boolean publicProfile, String handle) {
        String h = User.normalizeHandle(handle);
        tx.inTransaction(() -> {
            // shortcut: 兩人同時搶同一個 ID 時，後存的會撞到資料庫的 UNIQUE 而回 500；真的發生再改成鎖
            if (h != null && users.findByHandle(h).filter(other -> !other.equals(user)).isPresent()) {
                throw new ValidationException("這個 ID 已經有人使用");
            }
            user.editProfile(name, bio, publicProfile, h);
            users.save(user);
        });
    }

    /** 換頭貼（圖片編號）；null 表示移除。 */
    public void changeAvatar(User user, String imageId) {
        user.changeAvatar(imageId);
        tx.inTransaction(() -> users.save(user));
    }

    /** 公開的個人檔案，用編號或自訂 ID 找；不存在或沒有公開都當成找不到，不透露帳號是否存在。 */
    public User publicProfile(String key) {
        return users.findById(key).or(() -> users.findByHandle(key.toLowerCase(Locale.ROOT)))
                .filter(User::isPublicProfile)
                .orElseThrow(() -> new NotFoundException("找不到這個人"));
    }

    /** 依編號載入使用者與目前的角色；角色每次重新讀取，指派變動立即生效。 */
    public Optional<User> findUser(String userId) {
        return users.findById(userId).map(this::withRoles);
    }

    private static String resource(String name) {
        try (InputStream in = Objects.requireNonNull(AuthService.class.getResourceAsStream(name), name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private User withRoles(User user) {
        List<Role> roles = new ArrayList<>();
        if (members.isAdmin(user.getEmail())) {
            roles.add(new AdminRole());
        }
        members.unitsOf(user.getEmail()).forEach(unit -> roles.add(new OrganizerRole(unit)));
        user.replaceRoles(roles);
        return user;
    }

    private User create(Identity identity) {
        String id = users.nextId();
        LocalDateTime now = LocalDateTime.now(clock);
        User user = identity.isStudent()
                ? new Student(id, identity.email(), identity.studentId(), null, null, now)
                : new Staff(id, identity.email(), null, null, now);
        users.save(user);
        return user;
    }

    /** 教職員信箱只有被指派為管理員或主辦者時可以登入。 */
    private void requireAllowed(Identity identity) {
        if (!identity.isStudent() && !members.isAdmin(identity.email())
                && members.unitsOf(identity.email()).isEmpty()) {
            throw new EmailNotAllowedException("此信箱尚未被指派為管理員或主辦者");
        }
    }
}
