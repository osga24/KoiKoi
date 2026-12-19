package koikoi.core.auth;

/**
 * 由信箱判定的身分。
 *
 * @param email     正規化後（小寫）的信箱
 * @param studentId 學號（大寫）；教職員為 null
 */
public record Identity(String email, String studentId) {
    public boolean isStudent() {
        return studentId != null;
    }
}
