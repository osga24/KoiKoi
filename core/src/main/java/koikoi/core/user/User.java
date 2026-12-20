package koikoi.core.user;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import koikoi.core.exception.PermissionDeniedException;
import koikoi.core.exception.ValidationException;
import koikoi.core.unit.Unit;

/**
 * 使用者。身分（學生或教職員）由信箱決定、不會改變，所以用子類別表達；
 * 會變動的權限則放在 {@link Role}。
 */
public abstract class User {
    private final String id;
    private final String email;
    private String name;
    private LocalDateTime consentAt;
    private final LocalDateTime createdAt;
    private String avatarId;
    private String bio = "";
    private boolean publicProfile;
    private final List<Role> roles = new CopyOnWriteArrayList<>();

    protected User(String id, String email, String name, LocalDateTime consentAt, LocalDateTime createdAt) {
        this.id = id;
        this.email = email;
        this.name = name;
        this.consentAt = consentAt;
        this.createdAt = createdAt;
    }

    /** 能不能報名只看身分，與角色無關。 */
    public abstract boolean canRegister();

    /** 任一角色允許即可。 */
    public boolean can(Action action, Unit unit) {
        return roles.stream().anyMatch(r -> r.permits(action, unit));
    }

    /** 沒有權限時丟出 {@link PermissionDeniedException}。 */
    public void require(Action action, Unit unit) {
        if (!can(action, unit)) {
            throw new PermissionDeniedException("沒有權限");
        }
    }

    public boolean isAdmin() {
        return roles.stream().anyMatch(AdminRole.class::isInstance);
    }

    /** 選單由身分加上角色組成；頁面只負責畫出來。 */
    public List<MenuItem> getMenu() {
        List<MenuItem> menu = new ArrayList<>();
        menu.add(MenuItem.EXPLORE);
        menu.addAll(identityMenu());
        if (!roles.isEmpty()) {
            menu.add(MenuItem.MANAGE);
        }
        menu.add(MenuItem.PROFILE);
        return menu;
    }

    /** 身分專屬的選單項目，由子類別覆寫。 */
    protected List<MenuItem> identityMenu() {
        return List.of();
    }

    /** 首次登入尚未填姓名、同意個資告知。 */
    public boolean needsWelcome() {
        return consentAt == null;
    }

    /** 首次登入：填姓名並同意個資告知。 */
    public void completeWelcome(String name, LocalDateTime now) {
        rename(name);
        this.consentAt = now;
    }

    public void rename(String name) {
        if (name == null || name.isBlank() || name.strip().codePointCount(0, name.strip().length()) > 30) {
            throw new ValidationException("姓名必填，30 字以內");
        }
        this.name = name.strip();
    }

    /** 編輯個人檔案。公開時任何人都能用連結看到頭貼、姓名、自我介紹與參與紀錄。 */
    public void editProfile(String name, String bio, boolean publicProfile) {
        String b = bio == null ? "" : bio.strip();
        if (b.codePointCount(0, b.length()) > 150) {
            throw new ValidationException("自我介紹 150 字以內");
        }
        rename(name);
        this.bio = b;
        this.publicProfile = publicProfile;
    }

    /** 換頭貼；null 表示移除。 */
    public void changeAvatar(String imageId) {
        this.avatarId = imageId;
    }

    /** 從資料庫載入個人檔案欄位（由資料層呼叫，不檢查）。 */
    public void restoreProfile(String avatarId, String bio, boolean publicProfile) {
        this.avatarId = avatarId;
        this.bio = bio;
        this.publicProfile = publicProfile;
    }

    /** 重新設定角色（載入或指派變動時由資料層呼叫）。 */
    public void replaceRoles(List<Role> newRoles) {
        roles.clear();
        roles.addAll(newRoles);
    }

    public List<Role> getRoles() {
        return List.copyOf(roles);
    }

    public String getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getName() {
        return name;
    }

    public LocalDateTime getConsentAt() {
        return consentAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public String getAvatarId() {
        return avatarId;
    }

    public String getBio() {
        return bio;
    }

    public boolean isPublicProfile() {
        return publicProfile;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof User u && id.equals(u.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
