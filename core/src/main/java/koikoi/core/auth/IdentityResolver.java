package koikoi.core.auth;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** 依信箱判定身分：只接受學校網域（完全相符，不含子網域）。 */
public class IdentityResolver {
    private static final Pattern STUDENT_ID = Pattern.compile("^[a-z]\\d{8}$");
    private static final Pattern LOCAL_PART = Pattern.compile("^[a-z0-9._+-]+$");

    private final String domain;

    public IdentityResolver(String domain) {
        this.domain = domain.toLowerCase(Locale.ROOT);
    }

    /** 不是學校信箱時回傳 empty。 */
    public Optional<Identity> resolve(String email) {
        if (email == null) {
            return Optional.empty();
        }
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        int at = normalized.indexOf('@');
        if (at <= 0 || at != normalized.lastIndexOf('@')) {
            return Optional.empty();
        }
        String local = normalized.substring(0, at);
        if (!normalized.substring(at + 1).equals(domain) || !LOCAL_PART.matcher(local).matches()) {
            return Optional.empty();
        }
        String studentId = STUDENT_ID.matcher(local).matches() ? local.toUpperCase(Locale.ROOT) : null;
        return Optional.of(new Identity(normalized, studentId));
    }
}
