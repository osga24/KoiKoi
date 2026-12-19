package koikoi.core.unit;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.regex.Pattern;

import koikoi.core.exception.ValidationException;

/** 主辦單位。活動屬於單位而不是個人。 */
public class Unit {
    private static final Pattern COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");

    private final String id;
    private String name;
    private UnitType type;
    private String description;
    private String color;
    private boolean active;
    private final LocalDateTime createdAt;

    public Unit(String id, String name, UnitType type, String description, String color,
            boolean active, LocalDateTime createdAt) {
        this.id = id;
        this.createdAt = createdAt;
        this.active = active;
        update(name, type, description, color);
    }

    /** 修改基本資料；欄位不合法時丟出 {@link ValidationException}。 */
    public void update(String name, UnitType type, String description, String color) {
        if (name == null || name.isBlank() || name.strip().codePointCount(0, name.strip().length()) > 50) {
            throw new ValidationException("單位名稱必填，50 字以內");
        }
        if (type == null) {
            throw new ValidationException("請選擇單位類型");
        }
        if (color == null || !COLOR.matcher(color).matches()) {
            throw new ValidationException("代表色格式為 #RRGGBB");
        }
        this.name = name.strip();
        this.type = type;
        this.description = description == null ? "" : description.strip();
        this.color = color.toLowerCase();
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public UnitType getType() {
        return type;
    }

    public String getDescription() {
        return description;
    }

    public String getColor() {
        return color;
    }

    public boolean isActive() {
        return active;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Unit u && id.equals(u.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
