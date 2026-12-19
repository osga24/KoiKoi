package koikoi.core.user;

import koikoi.core.unit.Unit;

/**
 * 權限角色（Role Object）。角色會隨換屆變動，所以不做成 {@link User} 的子類別，
 * 而是由使用者持有多個角色。
 */
public abstract class Role {
    /** 此角色是否允許對 {@code unit} 執行 {@code action}；{@code unit} 可為 null（全系統操作）。 */
    public abstract boolean permits(Action action, Unit unit);
}
